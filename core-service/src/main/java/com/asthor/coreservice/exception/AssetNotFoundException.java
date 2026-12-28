package com.asthor.coreservice.exception;

import org.springframework.http.HttpStatus;

public class AssetNotFoundException extends ApiException {

    public AssetNotFoundException(Long id) {
        super(HttpStatus.NOT_FOUND, "ASSET_NOT_FOUND", "Asset " + id + " not found");
    }
}
