# Private pharmacy integration and review

## Citizen Layer to Sentinel

The Citizen Layer sends an application to `POST /api/v1/sentinel/pharmacy-integration-requests`. It supplies an `Idempotency-Key` equal to `externalRequestId` and the shared integration bearer token. Sentinel stores the validated request and returns HTTP `202` with a request ID and `PENDING_REVIEW`. Submission does not create a pharmacy or a G1 account.

Configure the same non-empty `PHARMACY_INTEGRATION_API_TOKEN` in the root `.env` for both `pharmacy-api` and `ms-citizen-multilingual`. The Citizen Layer calls Sentinel over the Compose network at `http://ms-pharmacy-sentinel:8004`; the integration endpoint is intentionally server-to-server and does not use a browser token.

## Admin review

Pharmacy administrators use **Administration → Secteur privé → Demandes d’intégration**, or open `/admin/officines-privees/demandes`. The API is restricted to a JWT with the `ADMIN_PHARMACIE` role:

| Action | Endpoint | Effect |
| --- | --- | --- |
| List/filter/page | `GET /api/v1/sentinel/admin/pharmacy-integration-requests?status=RECEIVED&page=0&size=25` | Returns application summaries without document content. Omit `status` to show all states. |
| Read application | `GET /api/v1/sentinel/admin/pharmacy-integration-requests/{requestId}` | Returns the submitted form and attached files. |
| Start review | `POST /api/v1/sentinel/admin/pharmacy-integration-requests/{requestId}/review` | Changes `RECEIVED` to `UNDER_REVIEW`. |
| Approve | `POST /api/v1/sentinel/admin/pharmacy-integration-requests/{requestId}/approve` | Verifies/reuses or creates the G1 pharmacist, creates a `PRIVATE` pharmacy, and assigns that pharmacist to it. Optional body: `{"note":"..."}`. |
| Reject | `POST /api/v1/sentinel/admin/pharmacy-integration-requests/{requestId}/reject` | Changes `UNDER_REVIEW` to `REJECTED`; body must include a non-empty `note`. |

The allowed flow is `RECEIVED → UNDER_REVIEW → APPROVED|REJECTED`. Approval is the only step that provisions the pharmacist and pharmacy. It uses the stable code `PRV-{requestId}` so a repeated request cannot create a second office. A rejected request stays in the review history and does not create either resource. G1 identity settings are `PHARMACY_ASSIGNMENT_G1_CLIENT_ID` and `PHARMACY_ASSIGNMENT_G1_CLIENT_SECRET`; the machine client needs the pharmacist directory/registration scopes agreed with G1. A G1 identity conflict or territory validation error is returned to the admin and leaves the application under review so it can be corrected and retried.

The form territory catalog currently matches Sentinel's demo territory seed. Replace it with the official shared Morocco territory catalog when the service owners provide that contract; do not accept client-supplied region/province/commune combinations that fail Sentinel's territory validation.

## Dispensation Kafka topics

Sentinel reads `PHARMACY_DISPENSATION_PRIVATE_TOPIC` and `PHARMACY_DISPENSATION_PUBLIC_TOPIC`. The root Compose stack creates both topics in its Kafka broker before starting `pharmacy-api` (`kafka-pharmacy-init`). Defaults are `g2.dispensation.private.completed` and `g4.dispensation.public.completed`; override them in the root `.env` if the consumer groups agree on different names. The service selects a topic from the office sector recorded by the backend, not from a request field. Public events go to the Group 4 topic; private events go to the private topic. Consumers must still agree on the final event schema and topic ownership before shared deployment.
