# Pharmacies et médicaments

La page Pharmacies affiche les pharmacies transmises par le service Pharmacy Sentinel. Ce ne sont pas des exemples de démonstration : le portail affiche les données du service partenaire, qui seul fait foi.

## Ce que montre la page Pharmacies aujourd'hui

La page interroge le service Pharmacy Sentinel et affiche les pharmacies qu'il renvoie : nom, adresse et province. On peut filtrer par ville ou par nom. Une recherche de médicament affiche les pharmacies où le service signale ce médicament disponible, avec la date de dernière mise à jour quand elle est fournie.

## Ce qui n'est pas disponible

- Aucun horaire d'ouverture : le service ne les transmet pas, et le bouton « Ouvert maintenant » reste désactivé. Le portail ne peut donc pas confirmer qu'une pharmacie est ouverte à une heure donnée.
- La disponibilité n'apparaît que quand Pharmacy Sentinel la signale : une pharmacie absente de la liste n'est pas une preuve de rupture ou de pénurie.
- Une liste vide ne prouve pas qu'aucune pharmacie n'existe : seul le service partenaire fait foi.
- Si le service ne répond pas, la page affiche un message d'indisponibilité au lieu d'afficher des données inventées.

## D'où viennent les données

Le portail lit l'interface publique de Pharmacy Sentinel au moment de la recherche : pharmacies, médicaments et disponibilité. Il ne modifie pas ces données et n'affiche aucune pharmacie en dehors de ce que le service renvoie.

## Que faire en attendant

Pour connaître les horaires d'une officine ou la disponibilité d'un médicament, adressez-vous directement à une pharmacie ou aux services de santé de votre province. Le portail ne peut pas répondre à cette question aujourd'hui.
