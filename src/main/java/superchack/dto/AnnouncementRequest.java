package superchack.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AnnouncementRequest(
        @NotBlank @Size(max = 120) String title,
        @NotBlank @Size(max = 4000) String content
) {
    public AnnouncementRequest {
        title = title == null ? null : title.strip();
        content = content == null ? null : content.strip();
    }
}
