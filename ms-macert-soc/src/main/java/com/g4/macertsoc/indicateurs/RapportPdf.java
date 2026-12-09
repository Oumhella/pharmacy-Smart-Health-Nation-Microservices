package com.g4.macertsoc.indicateurs;

import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.indicateurs.ServiceIndicateurs.Calcul;
import com.g4.macertsoc.indicateurs.ServiceIndicateurs.Indicateurs;
import com.g4.macertsoc.persistance.entite.Incident;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

/**
 * F12 · Rapport réglementaire (loi 05-20) au format PDF ({@code GET /indicateurs/rapport.pdf}, T27) :
 * synthèse des indicateurs puis registre des incidents de la période. Ni description, ni donnée patient,
 * ni compte : numéro, type, gravité, statut, dates et obligations légales.
 */
@Component
public class RapportPdf {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm 'UTC'", Locale.FRANCE)
            .withZone(ZoneId.of("UTC"));
    private static final Color BLEU = new Color(0x1F, 0x3A, 0x5F);
    private static final Color GRIS = new Color(0xEE, 0xF1, 0xF5);

    private final Font titre = police(Font.BOLD, 16, BLEU);
    private final Font sousTitre = police(Font.BOLD, 12, BLEU);
    private final Font normal = police(Font.NORMAL, 9, Color.BLACK);
    private final Font gras = police(Font.BOLD, 9, Color.BLACK);
    private final Font petit = police(Font.ITALIC, 8, Color.DARK_GRAY);

    public byte[] produire(Calcul calcul) {
        Indicateurs ind = calcul.indicateurs();
        ByteArrayOutputStream sortie = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 36, 36);
        try {
            PdfWriter.getInstance(doc, sortie);
            doc.addTitle("Rapport réglementaire maCERT-Santé");
            doc.addAuthor("S3 · ms-macert-soc");
            doc.open();

            doc.add(new Paragraph("maCERT-Santé · Rapport réglementaire des incidents de sécurité", titre));
            doc.add(new Paragraph("Loi 05-20 relative à la cybersécurité · loi 09-08 (CNDP)", petit));
            doc.add(new Paragraph("Période : du " + DATE.format(ind.du()) + " au " + DATE.format(ind.au())
                    + " · périmètre : " + (ServiceIndicateurs.NATIONAL.equals(ind.perimetre()) ? "national"
                    : ind.perimetre()) + " · généré le " + DATE.format(ind.genereLe()), normal));
            doc.add(espace());

            doc.add(new Paragraph("1. Synthèse", sousTitre));
            PdfPTable synthese = table(new float[]{3, 1});
            ligne(synthese, "Incidents déclarés ou détectés", ind.incidents());
            ligne(synthese, "dont critiques", ind.critiques());
            ligne(synthese, "dont fausses alertes", ind.faussesAlertes());
            ligne(synthese, "Incidents qualifiés", ind.qualification().qualifies());
            ligne(synthese, "Qualifiés dans le délai (4 h, 30 min si critique)", ind.qualification().dansDelai());
            ligne(synthese, "Taux de respect du délai", pct(ind.qualification().tauxDansDelaiPct()));
            ligne(synthese, "Délai moyen de qualification", ind.qualification().delaiMoyenMinutes() == null ? "-"
                    : ind.qualification().delaiMoyenMinutes() + " min");
            ligne(synthese, "Incidents non qualifiés hors délai", ind.qualification().nonQualifiesHorsDelai());
            ligne(synthese, "Recommandations émises (confirmées / bloquées / en retard)",
                    ind.recommandations().total() + " (" + ind.recommandations().confirmees() + " / "
                            + ind.recommandations().bloquees() + " / " + ind.recommandations().enRetard() + ")");
            ligne(synthese, "Avis à la CNDP", ind.obligations().avisCndp());
            ligne(synthese, "Signalements au maCERT national", ind.obligations().signalementsMacertNational());
            ligne(synthese, "Notifications M2 vers S2 (acquittées)", ind.obligations().notificationsM2() + " ("
                    + ind.obligations().notificationsM2Acquittees() + ")");
            ligne(synthese, "Enquêtes d'accès M4", ind.obligations().enquetesM4());
            doc.add(synthese);
            doc.add(espace());

            doc.add(new Paragraph("2. Répartition", sousTitre));
            PdfPTable repartition = table(new float[]{2, 1, 2, 1, 2, 1});
            entete(repartition, "Gravité", "Nombre", "Type", "Nombre", "Statut", "Nombre");
            Object[] gravites = ind.parGravite().entrySet().toArray();
            Object[] types = ind.parType().entrySet().toArray();
            Object[] statuts = ind.parStatut().entrySet().toArray();
            int lignes = Math.max(gravites.length, Math.max(types.length, statuts.length));
            for (int k = 0; k < lignes; k++) {
                cellulesCouple(repartition, k < gravites.length ? (Map.Entry<?, ?>) gravites[k] : null);
                cellulesCouple(repartition, k < types.length ? (Map.Entry<?, ?>) types[k] : null);
                cellulesCouple(repartition, k < statuts.length ? (Map.Entry<?, ?>) statuts[k] : null);
            }
            doc.add(repartition);
            doc.add(espace());

            doc.add(new Paragraph("3. Registre des incidents de la période", sousTitre));
            PdfPTable registre = table(new float[]{1.6f, 1.8f, 1, 1.6f, 1.6f, 1.4f, 1.6f, 0.8f, 0.9f});
            entete(registre, "Numéro", "Type", "Gravité", "Statut", "Déclaré le", "Établissement", "Qualifié le",
                    "CNDP", "maCERT");
            for (Incident i : calcul.incidents()) {
                cellule(registre, i.getNumero());
                cellule(registre, libelle(i.getType()));
                cellule(registre, libelle(i.getGravite()));
                cellule(registre, libelle(i.getStatut()));
                cellule(registre, DATE.format(i.getDateDeclaration()));
                cellule(registre, i.getEtablissementId() == null ? "-" : i.getEtablissementId());
                cellule(registre, i.getDateQualification() == null ? "-" : DATE.format(i.getDateQualification())
                        + (i.getDateQualification().isAfter(i.getEcheanceQualification()) ? " (hors délai)" : ""));
                cellule(registre, ouiNon(i.getNotificationCndp()));
                cellule(registre, ouiNon(i.getSignalementMacertNational()));
            }
            if (calcul.incidents().isEmpty()) {
                PdfPCell vide = new PdfPCell(new Phrase("Aucun incident sur la période.", normal));
                vide.setColspan(9);
                registre.addCell(vide);
            }
            doc.add(registre);
            doc.add(espace());
            doc.add(new Paragraph("Document produit automatiquement par S3 (maCERT-Santé & SOC). Il ne contient "
                    + "aucune donnée de santé ni donnée nominative de patient.", petit));
        } catch (DocumentException e) {
            throw new IllegalStateException("Production du rapport PDF impossible", e);
        } finally {
            if (doc.isOpen()) {
                doc.close();
            }
        }
        return sortie.toByteArray();
    }

    /* ------------------------------------------------------------------ mise en page */

    private static Font police(int style, float taille, Color couleur) {
        return FontFactory.getFont(FontFactory.HELVETICA, "Cp1252", true, taille, style, couleur);
    }

    private static Paragraph espace() {
        return new Paragraph(" ");
    }

    private static PdfPTable table(float[] largeurs) {
        PdfPTable t = new PdfPTable(largeurs);
        t.setWidthPercentage(100);
        t.setSpacingBefore(4);
        t.setHeaderRows(1);
        return t;
    }

    private void entete(PdfPTable t, String... titres) {
        for (String s : titres) {
            PdfPCell c = new PdfPCell(new Phrase(s, gras));
            c.setBackgroundColor(GRIS);
            c.setPadding(4);
            t.addCell(c);
        }
    }

    private void ligne(PdfPTable t, String libelle, Object valeur) {
        cellule(t, libelle);
        PdfPCell c = new PdfPCell(new Phrase(String.valueOf(valeur), gras));
        c.setHorizontalAlignment(Element.ALIGN_RIGHT);
        c.setPadding(4);
        t.addCell(c);
    }

    private void cellule(PdfPTable t, String texte) {
        PdfPCell c = new PdfPCell(new Phrase(texte, normal));
        c.setPadding(3);
        t.addCell(c);
    }

    private void cellulesCouple(PdfPTable t, Map.Entry<?, ?> e) {
        cellule(t, e == null ? "" : libelle(e.getKey()));
        cellule(t, e == null ? "" : String.valueOf(e.getValue()));
    }

    public static String libelle(Object valeur) {
        if (valeur instanceof Gravite g) {
            return switch (g) {
                case FAIBLE -> "Faible";
                case MOYEN -> "Moyen";
                case GRAVE -> "Grave";
                case CRITIQUE -> "Critique";
            };
        }
        if (valeur instanceof StatutIncident s) {
            return switch (s) {
                case DECLARE -> "Déclaré";
                case QUALIFIE -> "Qualifié";
                case EN_TRAITEMENT -> "En traitement";
                case EN_ATTENTE_CONFIRMATION -> "En attente de confirmation";
                case CLOS -> "Clos";
                case FAUSSE_ALERTE -> "Fausse alerte";
            };
        }
        if (valeur instanceof TypeIncident t) {
            return switch (t) {
                case CYBERATTAQUE -> "Cyberattaque";
                case RANCONGICIEL -> "Rançongiciel";
                case FUITE_DONNEES -> "Fuite de données";
                case COMPTE_COMPROMIS -> "Compte compromis";
                case INDISPONIBILITE -> "Indisponibilité";
                case HAMECONNAGE -> "Hameçonnage";
                case FAUSSE_ALERTE_PUBLIQUE -> "Fausse alerte publique";
                case INCIDENT_IA -> "Incident IA";
                case AUTRE -> "Autre";
            };
        }
        return String.valueOf(valeur);
    }

    private static String pct(Double valeur) {
        return valeur == null ? "-" : String.format(Locale.FRANCE, "%.1f %%", valeur);
    }

    private static String ouiNon(Boolean b) {
        return b == null ? "-" : (b ? "Oui" : "Non");
    }
}
