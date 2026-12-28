package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class EmptyFileException extends ApiException {

    public EmptyFileException() {
        super(HttpStatus.BAD_REQUEST, "Le fichier est vide");
    }
}