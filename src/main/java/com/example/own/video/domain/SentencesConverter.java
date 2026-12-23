package com.example.own.video.domain;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.List;
import java.util.stream.Collectors;

/** 문장 목록을 줄바꿈으로 이어 한 칸에 저장한다 */
@Converter
class SentencesConverter implements AttributeConverter<List<String>, String> {

    @Override
    public String convertToDatabaseColumn(List<String> sentences) {
        return sentences == null ? null : sentences.stream()
                .map(sentence -> sentence.replaceAll("\\s+", " ").strip())
                .collect(Collectors.joining("\n"));
    }

    @Override
    public List<String> convertToEntityAttribute(String column) {
        return column == null || column.isEmpty() ? List.of() : List.of(column.split("\n"));
    }
}
