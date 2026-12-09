package com.g3.msrecherche.dto.perimetre;

/**
 * 12 régions administratives du Maroc.
 * Le libellé est celui utilisé dans les rapports et le formulaire de dépôt.
 */
public enum Region {
    TANGER_TETOUAN_AL_HOCEIMA("tanger", "Tanger-Tétouan-Al Hoceïma"),
    ORIENTAL("oriental", "L'Oriental"),
    FES_MEKNES("fes", "Fès-Meknès"),
    RABAT_SALE_KENITRA("rabat", "Rabat-Salé-Kénitra"),
    BENI_MELLAL_KHENIFRA("beni_mellal", "Béni Mellal-Khénifra"),
    CASABLANCA_SETTAT("casablanca", "Casablanca-Settat"),
    MARRAKECH_SAFI("marrakech", "Marrakech-Safi"),
    DRAA_TAFILALET("draa_tafilalet", "Drâa-Tafilalet"),
    SOUSS_MASSA("souss_massa", "Souss-Massa"),
    GUELMIM_OUED_NOUN("guelmim_oued_noun", "Guelmim-Oued Noun"),
    LAAYOUNE_SAKIA_EL_HAMRA("laayoune_sakia_el_hamra", "Laâyoune-Sakia El Hamra"),
    DAKHLA_OUED_ED_DAHAB("dakhla_oued_ed_dahab", "Dakhla-Oued Ed-Dahab");

    private final String code;
    private final String libelle;

    Region(String code, String libelle) {
        this.code = code;
        this.libelle = libelle;
    }

    /** Code utilisé par les vues agrégées de l'entrepôt. */
    public String code() {
        return code;
    }

    /** Libellé officiel de la région. */
    public String libelle() {
        return libelle;
    }
}
