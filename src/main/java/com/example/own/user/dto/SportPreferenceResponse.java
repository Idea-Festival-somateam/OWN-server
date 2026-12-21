package com.example.own.user.dto;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import com.example.own.user.domain.SportPreference;

/** 관심 종목 하나 (contracts/api/02-profile.md의 sports). sportOther는 sport가 OTHER가 아니면 null이다. */
public record SportPreferenceResponse(Sport sport, String sportOther, Level level) {

    public static SportPreferenceResponse from(SportPreference preference) {
        return new SportPreferenceResponse(preference.getSport(), preference.getSportOther(), preference.getLevel());
    }
}
