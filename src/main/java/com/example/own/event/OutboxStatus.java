package com.example.own.event;

public enum OutboxStatus {
    /** 아직 구독자가 받았다고 확인되지 않음. 다시 발행 대상 */
    PENDING,
    /** 구독자 1명 이상이 받음 */
    PUBLISHED,
    /** 최대 횟수까지 다시 보냈지만 받은 구독자가 없음. 사람이 확인해야 한다 */
    FAILED
}
