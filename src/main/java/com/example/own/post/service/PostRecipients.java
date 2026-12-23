package com.example.own.post.service;

import com.example.own.participation.domain.Participation;
import com.example.own.post.domain.Post;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 모임이 바뀌었을 때 알릴 사람: 확정 참가자와 작성자. 바꾼 사람 본인은 뺀다. */
final class PostRecipients {

    private PostRecipients() {
    }

    static Set<Long> of(Post post, List<Participation> confirmed, long actorId) {
        Set<Long> recipients = new LinkedHashSet<>();
        confirmed.forEach(participation -> recipients.add(participation.getUserId()));
        recipients.add(post.getAuthorId());
        recipients.remove(actorId);
        return recipients;
    }
}
