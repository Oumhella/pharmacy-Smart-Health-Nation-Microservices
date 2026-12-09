package com.g4.mscertificationdmia.storage;

/** Infrastructure or integrity failure. Unchecked: the global handler turns it into a 500. */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
