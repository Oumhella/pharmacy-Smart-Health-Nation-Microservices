// Formats d'affichage communs (même locale que space-selector-ui).
const dateCourte = new Intl.DateTimeFormat("fr-MA", { day: "numeric", month: "short", year: "numeric" });
const dateHeure = new Intl.DateTimeFormat("fr-MA", {
  day: "numeric",
  month: "long",
  year: "numeric",
  hour: "2-digit",
  minute: "2-digit",
});

export const formaterDate = (iso: string) => dateCourte.format(new Date(iso));
export const formaterDateHeure = (iso: string) => dateHeure.format(new Date(iso));
