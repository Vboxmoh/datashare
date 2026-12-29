package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class WrongFilePasswordException extends ApiException {

    public WrongFilePasswordException() {
        super(HttpStatus.UNAUTHORIZED, "Le mot de passe est incorrect");
    }
}