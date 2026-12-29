package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class InvalidFilePasswordException extends ApiException {

    public InvalidFilePasswordException() {
        super(HttpStatus.BAD_REQUEST, "Le mot de passe du fichier doit contenir au moins 6 caractères");
    }
}