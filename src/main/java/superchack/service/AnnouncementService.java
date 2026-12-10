package superchack.service;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import superchack.dto.AnnouncementRequest;
import superchack.dto.AnnouncementResponse;
import superchack.entity.Announcement;
import superchack.repository.AnnouncementRepository;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AnnouncementService {
    private final AnnouncementRepository announcements;

    public AnnouncementResponse publish(AnnouncementRequest request) {
        var announcement = new Announcement(request.title(), request.content());
        return AnnouncementResponse.from(announcements.save(announcement));
    }

    private Announcement existing(long id) {
        return announcements.findForChange(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public AnnouncementResponse edit(long id, AnnouncementRequest request) {
        Announcement announcement = existing(id);
        announcement.edit(request.title(), request.content());
        return AnnouncementResponse.from(announcement);
    }

    @Transactional
    public void delete(long id) {
        announcements.delete(existing(id));
    }

    public List<AnnouncementResponse> list() {
        return announcements.findAllByOrderByCreatedAtDescIdDesc().stream()
                .map(AnnouncementResponse::from)
                .toList();
    }
}
