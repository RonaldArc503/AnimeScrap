package com.example.anime.comments;

import com.google.firebase.firestore.DocumentSnapshot;

import java.util.Date;

final class EpisodeComment {
    final String id;
    final String authorId;
    final String authorName;
    final String avatarUrl;
    final String text;
    final Date createdAt;
    final boolean spoiler;
    final long likes;
    final boolean deleted;

    EpisodeComment(String id, String authorId, String authorName, String avatarUrl,
            String text, Date createdAt, boolean spoiler, long likes, boolean deleted) {
        this.id = id;
        this.authorId = authorId;
        this.authorName = authorName;
        this.avatarUrl = avatarUrl;
        this.text = text;
        this.createdAt = createdAt;
        this.spoiler = spoiler;
        this.likes = likes;
        this.deleted = deleted;
    }

    static EpisodeComment from(DocumentSnapshot document) {
        Long likes = document.getLong("likes");
        return new EpisodeComment(document.getId(), document.getString("authorId"),
                document.getString("authorName"), document.getString("authorAvatarUrl"),
                document.getString("text"), document.getDate("createdAt"),
                Boolean.TRUE.equals(document.getBoolean("spoiler")), likes == null ? 0 : likes,
                Boolean.TRUE.equals(document.getBoolean("deleted")));
    }
}
