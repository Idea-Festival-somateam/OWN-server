package com.example.own.post.domain;

import com.example.own.user.domain.Gender;
import com.example.own.user.domain.Level;

/** 참가 조건 (PRD BR-02). 값이 null이면 그 조건은 없다. */
public record PostConditions(Level levelMin, Level levelMax, Gender gender, Integer ageMin, Integer ageMax) {

    public static final PostConditions NONE = new PostConditions(null, null, null, null, null);
}
