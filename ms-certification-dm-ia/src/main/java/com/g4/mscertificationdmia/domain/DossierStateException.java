package com.g4.mscertificationdmia.domain;

import com.g4.mscertificationdmia.api.ApiException;
import org.springframework.http.HttpStatus;

/** 409 DOSSIER_STATE_INVALID */
public class DossierStateException extends ApiException {

    public DossierStateException(DossierStatus from, DossierStatus to) {
        super(HttpStatus.CONFLICT, "DOSSIER_STATE_INVALID",
                from == to
                        ? "The dossier is already in state " + from + "."
                        : "A dossier in state " + from + " cannot move to " + to + ".");
    }

    public DossierStateException(String message) {
        super(HttpStatus.CONFLICT, "DOSSIER_STATE_INVALID", message);
    }
}
