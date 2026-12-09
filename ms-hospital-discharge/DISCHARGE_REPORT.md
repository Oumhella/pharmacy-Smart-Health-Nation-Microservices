# Compte rendu médical de sortie — étape 8

G4 reste propriétaire du DPI. Le contrat G4 disponible ne permet pas de lire et modifier un brouillon : son mock d'écriture ne conserve que des références. `ReportDraftStore` sépare donc le stockage du service ; `LocalReportDraftStore` conserve le contenu uniquement en mémoire sous le profil explicite `local` (exclu si `mysql`, `prod` ou `production` est actif). Il est perdu au redémarrage et ne constitue ni une publication ni un stockage clinique de production. Hors local, l'absence de stockage donne 503 ; aucun succès G4 n'est simulé. Medical Scribe possède son propre flux et aucun raccordement n'est présumé.

Le service vérifie le JWT médecin, l'établissement, le médecin responsable et l'association G4 du séjour. Les champs de contexte sont en lecture seule. Seules les informations fournies par le résumé clinique sont préremplies ; le médecin peut les modifier. Un brouillon incomplet est accepté. La complétion exige motif, diagnostic principal, évolution, état de sortie et conclusion. La sauvegarde d'un contenu modifié après complétion remet REPORT à PENDING ; une nouvelle complétion est nécessaire. Les autres étapes, le statut global et `medicalValidatedAt` ne changent pas. Les événements `REPORT_DRAFT_SAVED`, `REPORT_REOPENED` et `REPORT_COMPLETED` contiennent des métadonnées sans contenu médical. La complétion répétée ne crée pas de nouvel événement.

Le stockage local et l'écriture transactionnelle des métadonnées sont sérialisés dans l'instance ; en cas d'échec de transaction la version mémoire précédente est restaurée. Cette garantie est limitée à un seul processus et ne constitue pas une transaction distribuée avec G4. Un stockage durable, sa concurrence, la publication et la reprise après panne devront être définis avec G4 avant tout usage réel.

## API

Toutes les routes exigent un médecin authentifié autorisé :

- `GET /api/v1/discharge/{id}/report` : contexte, contenu proposé ou brouillon, `draftExists`, `completed`, `editable` et `updatedAt`.
- `PUT /api/v1/discharge/{id}/report` : enregistre le brouillon, sans le terminer. Les champs sont facultatifs et limités chacun à 10 000 caractères.
- `POST /api/v1/discharge/{id}/report/complete` : valide le brouillon déjà enregistré et termine REPORT.

Exemple de corps PUT, avec données fictives :

```json
{"admissionReason":"Motif fictif","mainDiagnosis":"Diagnostic fictif","associatedDiagnoses":"","examinations":"","treatments":"","clinicalEvolution":"Évolution fictive","dischargeCondition":"Stable","conclusion":"Conclusion fictive"}
```

Les réponses sont 200 en cas de succès ; 400 pour des données invalides ou incomplètes ; 401 sans identité ; 403 si le médecin, le rôle ou l'établissement ne correspond pas ; 404 si le workflow est absent ; 409 si le workflow n'est plus modifiable ; 503 si le stockage ou G4 est indisponible. Les trois opérations ne publient aucun document dans le DPI. Les champs cliniques ne sont pas ajoutés aux événements ou à `discharge_db`.

## Démarrage et vérification

Voir [README.md](README.md) et [SECURITE_G1.md](SECURITE_G1.md) pour les profils et démarrages actuels. `ENC-001` est un séjour fictif local. La validation médicale finale est disponible localement après satisfaction des prérequis ; la publication G4 réelle reste indisponible.
