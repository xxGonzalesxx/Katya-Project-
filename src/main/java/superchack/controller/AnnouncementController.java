package superchack.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import superchack.dto.AnnouncementRequest;
import superchack.dto.AnnouncementResponse;
import superchack.service.AnnouncementService;
import java.util.List;

@RestController
@RequestMapping("/api/news")
@RequiredArgsConstructor
public class AnnouncementController {
    private final AnnouncementService announcements;

    @GetMapping
    public List<AnnouncementResponse> list() {
        return announcements.list();
    }

    @PutMapping("/{id}")
    public AnnouncementResponse edit(@PathVariable long id, @Valid @RequestBody AnnouncementRequest request) {
        return announcements.edit(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        announcements.delete(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementResponse publish(@Valid @RequestBody AnnouncementRequest request) {
        return announcements.publish(request);
    }
}
