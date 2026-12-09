# Ordonnance de sortie — étape 9

G4 reste la source du DPI : le résumé clinique existant fournit des traitements à consulter uniquement, sans reprise automatique dans l'ordonnance. Aucun contrat réel de brouillon ou de publication MedicationRequest n'est confirmé. Le stockage `ReportDraftStore` est étendu aux ordonnances, en mémoire uniquement avec le profil `local`, exclu si `mysql`, `prod` ou `production` est actif. Les contenus et justifications disparaissent au redémarrage et ne sont jamais enregistrés dans les événements ou les tables du workflow. Hors local, le stockage retourne 503 ; aucune publication G4 n'est annoncée. La garantie de cohérence mémoire/JPA et la sérialisation ne valent que pour une instance locale ; une transaction distribuée, la persistance et les modalités de reprise restent à définir avec G4.

Un médecin authentifié, responsable du séjour dans son établissement actif, peut enregistrer un brouillon incomplet. La complétion exige au moins un médicament avec nom, dosage, quantité par prise, fréquence, voie et durée. Un médecin peut aussi confirmer l'absence d'ordonnance avec une justification. Cette décision remplace la liste de médicaments : `confirmReplacement=true` est requis lorsque le brouillon contient des médicaments. Après une modification d'un document terminé ou d'une décision non applicable, l'étape revient à `PENDING` et ses métadonnées de complétion sont effacées. Le workflow et les autres étapes ne changent pas. Les statuts `COMPLETED` et `NOT_APPLICABLE` satisfont le prérequis de la validation médicale locale.

Les événements `PRESCRIPTION_DRAFT_SAVED`, `PRESCRIPTION_REOPENED`, `PRESCRIPTION_COMPLETED` et `PRESCRIPTION_NOT_APPLICABLE` ne contiennent aucune donnée clinique. Les répétitions de complétion et de confirmation identique ne produisent pas de nouvel événement.

## API

Toutes les routes sont sous `/api/v1/discharge/{id}/prescription` : `GET /` lit contexte, traitements de référence, contenu, statut et date ; `PUT /` enregistre un brouillon ; `POST /complete` termine un brouillon enregistré ; `POST /not-applicable` confirme l'absence d'ordonnance. Les valeurs possibles de statut sont `PENDING`, `COMPLETED`, `NOT_APPLICABLE`.

Exemple de PUT avec données fictives :

```json
{"prescriptionRequired":true,"medications":[{"id":"ligne-1","medicationName":"Médicament fictif","medicationCode":null,"dosage":"Dosage fictif","pharmaceuticalForm":"comprimé","dose":"1","frequency":"quotidien","route":"orale","duration":"5 jours","quantity":"5","instructions":""}],"generalInstructions":"","justification":null}
```

Exemple d'absence : `{"justification":"Justification fictive","confirmReplacement":true}`. La réponse est 200 en cas de succès, 400 pour les données invalides, 401 sans identité, 403 pour un accès interdit, 404 pour un workflow absent, 409 pour un dossier verrouillé ou un remplacement non confirmé, et 503 lorsque le stockage ou G4 est indisponible. Aucune identité ni établissement ne provient du corps de la requête.

## Développement local

Voir [README.md](README.md) et [SECURITE_G1.md](SECURITE_G1.md) pour les profils et démarrages actuels. `ENC-001` est fictif. Le formulaire ne constitue pas une aide à la prescription et ne propose aucun catalogue pharmaceutique officiel.
