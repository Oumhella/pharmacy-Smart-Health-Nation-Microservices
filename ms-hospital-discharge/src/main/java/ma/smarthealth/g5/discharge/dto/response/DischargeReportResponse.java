package ma.smarthealth.g5.discharge.dto.response;

import java.time.Instant;
import ma.smarthealth.g5.discharge.dto.request.DischargeReportRequest;

public record DischargeReportResponse(DischargeContextResponse context, DischargeReportRequest content,
        boolean draftExists, boolean completed, boolean editable, Instant updatedAt) {}
