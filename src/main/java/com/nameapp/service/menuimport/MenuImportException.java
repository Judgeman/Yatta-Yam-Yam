package com.nameapp.service.menuimport;

/** A menu could not be read; the message is shown to the user as is. */
public class MenuImportException extends RuntimeException {

    public MenuImportException(String message) {
        super(message);
    }

    public MenuImportException(String message, Throwable cause) {
        super(message, cause);
    }
}
