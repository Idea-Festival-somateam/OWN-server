package com.example.own.post.dto;

/** 클럽 모집글의 클럽. 개인 모집글이거나 해체된 클럽의 글이면 응답에서 null이다. */
public record PostClubResponse(long clubId, String name) {
}
