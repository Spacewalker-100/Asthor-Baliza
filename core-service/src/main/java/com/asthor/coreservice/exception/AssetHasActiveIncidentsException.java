package com.asthor.coreservice.exception;

import org.springframework.http.HttpStatus;

public class AssetHasActiveIncidentsException extends ApiException {

    public AssetHasActiveIncidentsException(Long id) {
        super(HttpStatus.CONFLICT, "ASSET_HAS_ACTIVE_INCIDENTS",
                "Asset " + id + " has open or in progress incidents");
    }
}
