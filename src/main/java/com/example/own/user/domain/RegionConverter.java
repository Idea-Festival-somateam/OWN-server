package com.example.own.user.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/**
 * {@link Region}을 DB에 시·군·구 코드 5자리 문자열로 저장한다 (posts.region, user_regions.region).
 * autoApply라서 새로 만드는 Region 필드에도 저절로 걸린다. 그래도 지금 필드에는 @Convert를 적어 둔다.
 * DB에 없는 코드가 있으면 읽을 때 실패한다. 옛 enum 값(BUK_GU 등)은 db/changes/2026-12-23_region_nationwide.sql로 먼저 바꾼다.
 */
@Converter(autoApply = true)
public class RegionConverter implements AttributeConverter<Region, String> {

    @Override
    public String convertToDatabaseColumn(Region region) {
        return region == null ? null : region.code();
    }

    @Override
    public Region convertToEntityAttribute(String code) {
        return code == null ? null : Region.of(code);
    }
}
