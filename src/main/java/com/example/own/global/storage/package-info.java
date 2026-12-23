/**
 * 사진 저장. 프로필 사진(02-profile.md), 모집글 사진(03-posts.md), 클럽 사진(09-club.md)이 같이 쓴다 (PRD 13장: AWS S3, Spring 경유).
 *
 * <pre>
 * UploadedImage image = UploadedImage.from(multipartFile); // jpg·png, 5MB 이하가 아니면 BusinessException. 촬영 위치(GPS)는 지워진다
 * if (!imageUploadLimiter.tryAcquire(userId)) throw new BusinessException(ErrorCode.RATE_LIMITED); // 하루 30번, 프로필·모집글·클럽 합산
 * String url = imageStorage.store("post", userId + "_" + clock.instant().getEpochSecond(), image);
 * </pre>
 *
 * S3 업로드는 DB 트랜잭션 밖에서 한다. 업로드가 끝난 뒤 짧은 트랜잭션으로 주소만 저장한다.
 */
package com.example.own.global.storage;
