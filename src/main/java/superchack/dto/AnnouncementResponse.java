package superchack.dto;

import superchack.entity.Announcement;
import java.time.Instant;

public record AnnouncementResponse(Long id, String title, String content, Instant createdAt, Instant updatedAt) {
    public static AnnouncementResponse from(Announcement announcement) {
        return new AnnouncementResponse(announcement.getId(), announcement.getTitle(),
                announcement.getContent(), announcement.getCreatedAt(), announcement.getUpdatedAt());
    }
}
