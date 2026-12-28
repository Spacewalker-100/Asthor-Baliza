package com.asthor.coreservice.exception;

import org.springframework.http.HttpStatus;

public class AssetDecommissionedException extends ApiException {

    public AssetDecommissionedException(Long id) {
        super(HttpStatus.CONFLICT, "ASSET_DECOMMISSIONED", "Asset " + id + " is decommissioned");
    }
}
