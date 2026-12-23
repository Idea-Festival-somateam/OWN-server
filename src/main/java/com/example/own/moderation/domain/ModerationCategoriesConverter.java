package com.example.own.moderation.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/** 걸린 항목들을 'INSULT,HATE'처럼 한 칸에 담는다. 걸리지 않았으면 빈 문자열이다. */
@Converter
public class ModerationCategoriesConverter implements AttributeConverter<List<ModerationCategory>, String> {

    @Override
    public String convertToDatabaseColumn(List<ModerationCategory> categories) {
        return categories.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public List<ModerationCategory> convertToEntityAttribute(String value) {
        return value.isEmpty() ? List.of() : Arrays.stream(value.split(",")).map(ModerationCategory::valueOf).toList();
    }
}
