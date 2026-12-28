package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class ForbiddenFileTypeException extends ApiException {

    public ForbiddenFileTypeException() {
        super(HttpStatus.BAD_REQUEST, "Ce type de fichier n'est pas autorisé");
    }
}