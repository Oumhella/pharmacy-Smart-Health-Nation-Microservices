"""Chargeur des vocabulaires OHDSI Athena dans le schéma ``vocab`` (étape 3).

Usage
-----
    python -m scripts.charger_vocab /chemin/vers/athena
    python -m scripts.charger_vocab /chemin/vers/athena --relations "Maps to,<relation ATC>"
    python -m scripts.charger_vocab /chemin/vers/athena --ancestor

Le dossier est passé en argument : jamais codé en dur. La connexion vient de
``--dsn`` ou, à défaut, de la variable d'environnement ``DATABASE_URL`` (celle
que lit ``app/config.py``).

Points d'implémentation
-----------------------
* Les fichiers Athena sont des TSV (extension ``.csv``) avec une ligne d'en-tête.
* Chaque fichier est lu **en flux** (ligne par ligne) et copié via ``COPY`` :
  il n'est jamais chargé entièrement en mémoire (CONCEPT_RELATIONSHIP.csv peut
  peser plusieurs Go).
* ``COPY`` ne filtre pas : pour ``--relations``, seules les lignes dont
  ``relationship_id`` figure dans la liste sont écrites dans le flux.
* Les libellés contiennent des guillemets : on cite avec ``QUOTE E'\\x01'``,
  caractère absent des données, pour qu'ils restent littéraux.
* Les dates Athena sont au format ``YYYYMMDD`` et sont chargées dans des
  colonnes ``DATE``.
* ``TRUNCATE`` + ``COPY`` dans une seule transaction : l'opération est
  rejouable sans doublon et atomique (échec en cours => aucune modification).
* Un fichier absent est ignoré avec un message d'information (jamais d'erreur).
* ``CONCEPT`` et ``CONCEPT_RELATIONSHIP`` sont indispensables à la traduction
  des codes ; les autres tables sont optionnelles.

Licence : les fichiers Athena ne doivent jamais être versionnés ni recopiés.
"""

from __future__ import annotations

import argparse
import os
import pathlib
import sys

import psycopg

# Colonnes attendues, dans l'ordre des fichiers Athena.
COLONNES: dict[str, tuple[str, ...]] = {
    "concept": (
        "concept_id", "concept_name", "domain_id", "vocabulary_id",
        "concept_class_id", "standard_concept", "concept_code",
        "valid_start_date", "valid_end_date", "invalid_reason",
    ),
    "vocabulary": (
        "vocabulary_id", "vocabulary_name", "vocabulary_reference",
        "vocabulary_version", "vocabulary_concept_id",
    ),
    "domain": ("domain_id", "domain_name", "domain_concept_id"),
    "concept_relationship": (
        "concept_id_1", "concept_id_2", "relationship_id",
        "valid_start_date", "valid_end_date", "invalid_reason",
    ),
    "concept_ancestor": (
        "ancestor_concept_id", "descendant_concept_id",
        "min_levels_of_separation", "max_levels_of_separation",
    ),
}

# Nom de fichier Athena par table.
FICHIERS: dict[str, str] = {
    "concept": "CONCEPT.csv",
    "vocabulary": "VOCABULARY.csv",
    "domain": "DOMAIN.csv",
    "concept_relationship": "CONCEPT_RELATIONSHIP.csv",
    "concept_ancestor": "CONCEPT_ANCESTOR.csv",
}

# "Maps to" est toujours chargée. La relation ATC -> RxNorm d'Athena n'a PAS pu
# être constatée (fichiers sous licence absents) : elle n'est donc pas supposée
# ici. La fournir explicitement via --relations une fois vérifiée sur les
# fichiers.
RELATIONS_PAR_DEFAUT: tuple[str, ...] = ("Maps to",)

# Caractère de citation absent des données : les guillemets restent littéraux.
_GUIL = "\x01"

# Position de relationship_id dans CONCEPT_RELATIONSHIP.csv.
_COL_RELATION = 2


def _copier(
    cur: psycopg.Cursor,
    table: str,
    chemin: pathlib.Path,
    colonnes: tuple[str, ...],
    filtrer=None,
) -> int:
    """Copie un TSV (avec en-tête) dans ``vocab.<table>`` en flux.

    ``filtrer(ligne)`` renvoie True pour conserver la ligne. Retourne le nombre
    de lignes copiées. Le fichier n'est jamais chargé entièrement en mémoire.
    """
    cible = ", ".join(colonnes)
    requete = (
        f"COPY vocab.{table} ({cible}) FROM STDIN "
        f"WITH (FORMAT csv, DELIMITER E'\\t', QUOTE E'{_GUIL}')"
    )
    n = 0
    with open(chemin, "r", encoding="utf-8", newline="") as f:
        f.readline()  # en-tête Athena
        with cur.copy(requete) as copie:
            for ligne in f:
                ligne = ligne.rstrip("\r\n")
                if not ligne.strip():
                    continue
                if filtrer is not None and not filtrer(ligne):
                    continue
                copie.write(ligne + "\n")
                n += 1
    return n


def _filtrer_relations(relations: set[str]):
    """Fabrique le filtre de lignes sur ``relationship_id`` (colonne 3)."""

    def _garde(ligne: str) -> bool:
        champs = ligne.split("\t")
        return len(champs) > _COL_RELATION and champs[_COL_RELATION] in relations

    return _garde


def _charger_table(
    cur: psycopg.Cursor,
    dossier: pathlib.Path,
    table: str,
    log,
    filtrer=None,
) -> int | None:
    """Vide puis recharge une table. Retourne le nombre de lignes, ou None."""
    chemin = dossier / FICHIERS[table]
    if not chemin.exists():
        log(f"  {FICHIERS[table]:<26} : absent (ignoré)")
        return None
    cur.execute(f"TRUNCATE vocab.{table}")
    n = _copier(cur, table, chemin, COLONNES[table], filtrer=filtrer)
    log(f"  {FICHIERS[table]:<26} : {n} ligne(s)")
    return n


def charger(
    dossier,
    dsn: str,
    relations,
    ancestor: bool = False,
    log=print,
) -> dict[str, int | None]:
    """Recharge le schéma ``vocab`` depuis les fichiers Athena du dossier.

    ``relations`` : ensemble des ``relationship_id`` à conserver dans
    ``concept_relationship``. ``ancestor`` : charger aussi ``concept_ancestor``
    (table volumineuse, opt-in). Renvoie le nombre de lignes par table.
    """
    dossier = pathlib.Path(dossier)
    relations = set(relations)
    comptes: dict[str, int | None] = {}
    with psycopg.connect(dsn) as conn:
        with conn.cursor() as cur:
            with conn.transaction():
                comptes["concept"] = _charger_table(cur, dossier, "concept", log)
                comptes["concept_relationship"] = _charger_table(
                    cur, dossier, "concept_relationship", log,
                    filtrer=_filtrer_relations(relations),
                )
                comptes["vocabulary"] = _charger_table(cur, dossier, "vocabulary", log)
                comptes["domain"] = _charger_table(cur, dossier, "domain", log)
                if ancestor:
                    comptes["concept_ancestor"] = _charger_table(
                        cur, dossier, "concept_ancestor", log
                    )
    return comptes


def main(argv=None) -> int:
    analyseur = argparse.ArgumentParser(
        description="Charge les vocabulaires Athena dans le schéma vocab.",
    )
    analyseur.add_argument("dossier", help="dossier des fichiers CSV Athena")
    analyseur.add_argument(
        "--dsn", default=None,
        help="chaîne de connexion PostgreSQL (défaut : $DATABASE_URL)",
    )
    analyseur.add_argument(
        "--relations", default=",".join(RELATIONS_PAR_DEFAUT),
        help="relationship_id à charger, séparés par des virgules "
             "(défaut : \"Maps to\")",
    )
    analyseur.add_argument(
        "--ancestor", action="store_true",
        help="charger aussi CONCEPT_ANCESTOR.csv (volumineux)",
    )
    args = analyseur.parse_args(argv)

    dsn = args.dsn or os.environ.get("DATABASE_URL")
    if not dsn:
        print(
            "Erreur : aucune connexion. Passer --dsn ou définir DATABASE_URL.",
            file=sys.stderr,
        )
        return 2

    relations = {r.strip() for r in args.relations.split(",") if r.strip()}
    if not relations:
        relations = set(RELATIONS_PAR_DEFAUT)

    print(f"Dossier   : {args.dossier}")
    print(f"Relations : {', '.join(sorted(relations))}")
    print(f"Ancestor  : {'oui' if args.ancestor else 'non'}")
    charger(args.dossier, dsn, relations, ancestor=args.ancestor)
    print("Terminé.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
