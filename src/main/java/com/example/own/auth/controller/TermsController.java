package com.example.own.auth.controller;

import com.example.own.auth.domain.Terms;
import com.example.own.auth.domain.TermsCatalog;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 가입 약관 목록 (contracts/api/01-auth.md). */
@RestController
public class TermsController {

    private final TermsCatalog catalog;

    public TermsController(TermsCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/v1/terms")
    public List<Terms> terms() {
        return catalog.current();
    }
}
