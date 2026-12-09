# Intégration G4 : état et décisions

Le contrat interne `G4DpiClient` distingue les opérations administratives P4 des DTO médicaux P3. Les modèles Java et les fixtures ne constituent pas un contrat G4 confirmé. Les détails des routes utilisées, des comportements indisponibles et des décisions à confirmer sont centralisés dans [API_REFERENCE.md](API_REFERENCE.md) ; la configuration MySQL et ses limites sont dans [MYSQL_G4_INTEGRATION.md](MYSQL_G4_INTEGRATION.md).

En profil `local`, `LocalG4DpiClient` et les brouillons médicaux sont fictifs et en mémoire. Le mock `dev`/`test` est réservé aux profils explicitement configurés. Hors local, `HttpG4DpiClient` comporte deux lectures administratives historiques non confirmées ; sa recherche de séjour par identifiant renvoie vide et sa clôture renvoie faux. Les opérations documentaires médicales ne sont pas implémentées sur cet adaptateur. Ces comportements ne démontrent ni l'absence d'un séjour ni une publication ou clôture réelle.
