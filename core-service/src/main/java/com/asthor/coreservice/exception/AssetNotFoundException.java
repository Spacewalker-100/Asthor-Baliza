package com.asthor.coreservice.exception;

public class AssetNotFoundException extends RuntimeException {

    public AssetNotFoundException(Long id) {
        super("Asset " + id + " not found");
    }
}
