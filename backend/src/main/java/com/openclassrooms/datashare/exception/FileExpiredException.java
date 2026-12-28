package com.openclassrooms.datashare.exception;

import org.springframework.http.HttpStatus;

public class FileExpiredException extends ApiException {

    public FileExpiredException() {
        super(HttpStatus.GONE, "Ce fichier n'est plus disponible en téléchargement car il a expiré.");
    }
}