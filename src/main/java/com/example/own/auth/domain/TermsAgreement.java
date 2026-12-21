package com.example.own.auth.domain;

import com.example.own.user.domain.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

/** 약관 동의 기록: 누가, 어떤 약관의 몇 번째 버전에, 언제 동의했는지 (PRD FR-AUTH-08). */
@Entity
@Table(name = "terms_agreements", uniqueConstraints = @UniqueConstraint(
        name = "uk_terms_agreements_user_terms_version", columnNames = {"user_id", "terms_code", "version"}))
public class TermsAgreement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "terms_code", nullable = false, updatable = false, length = 30)
    private String termsCode;

    @Column(nullable = false, updatable = false)
    private int version;

    @Column(name = "agreed_at", nullable = false, updatable = false)
    private Instant agreedAt;

    protected TermsAgreement() {
    }

    public TermsAgreement(User user, Terms terms, Instant agreedAt) {
        this.user = user;
        this.termsCode = terms.termsCode();
        this.version = terms.version();
        this.agreedAt = agreedAt;
    }
}
