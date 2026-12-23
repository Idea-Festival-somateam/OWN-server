package com.example.own.grade.domain;

import com.example.own.user.domain.Level;
import com.example.own.user.domain.Sport;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.ArrayList;
import java.util.List;

/**
 * 한 사람의 한 종목 OWN 등급 (PRD v2 BR-102~105). 경기 결과가 처음 반영될 때 그때의 AI 영상 등급, 없으면 본인 수준에서
 * 시작해 만든다. 그 전에는 줄이 없고 영상 등급이나 본인 수준이 곧 OWN 등급이다.
 */
@Entity
@Table(name = "own_levels",
        uniqueConstraints = @UniqueConstraint(name = "uk_own_levels_user_sport", columnNames = {"user_id", "sport"}))
public class OwnLevel {

    /** 반영된 최근 경기 중에서 보는 수 (BR-105) */
    static final int WINDOW = 5;
    /** 한 단계 움직이는 데 필요한 경기 수 (BR-105) */
    static final int MOVE_AT = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private Sport sport;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Level level;

    /** 등급이 마지막으로 바뀐 뒤의 경기 결과. 오래된 것부터 최대 5개를 첫 글자(H, S, L)로 적는다 */
    @Column(nullable = false, length = WINDOW)
    private String recent = "";

    protected OwnLevel() {
    }

    public OwnLevel(long userId, Sport sport, Level start) {
        this.userId = userId;
        this.sport = sport;
        this.level = start;
    }

    /**
     * 경기 결과 하나를 반영한다. 5경기가 쌓여야 움직이고, 바뀌면 다시 5경기를 모은다. 고급 위, 입문 아래로는 가지 않는다.
     *
     * @return 등급이 바뀌었으면 true
     */
    public boolean apply(GameOutcome outcome) {
        List<GameOutcome> window = new ArrayList<>();
        recent.chars().forEach(c -> window.add(fromCode((char) c)));
        window.add(outcome);
        if (window.size() > WINDOW) {
            window.remove(0);
        }
        Level next = level;
        if (window.size() == WINDOW) {
            if (count(window, GameOutcome.HIGHER) >= MOVE_AT && level.ordinal() < Level.values().length - 1) {
                next = Level.values()[level.ordinal() + 1];
            } else if (count(window, GameOutcome.LOWER) >= MOVE_AT && level.ordinal() > 0) {
                next = Level.values()[level.ordinal() - 1];
            }
        }
        if (next != level) {
            level = next;
            recent = "";
            return true;
        }
        StringBuilder codes = new StringBuilder();
        window.forEach(result -> codes.append(result.name().charAt(0)));
        recent = codes.toString();
        return false;
    }

    private static GameOutcome fromCode(char code) {
        return switch (code) {
            case 'H' -> GameOutcome.HIGHER;
            case 'L' -> GameOutcome.LOWER;
            default -> GameOutcome.SAME;
        };
    }

    private static long count(List<GameOutcome> window, GameOutcome outcome) {
        return window.stream().filter(outcome::equals).count();
    }

    public Long getUserId() {
        return userId;
    }

    public Sport getSport() {
        return sport;
    }

    public Level getLevel() {
        return level;
    }
}
