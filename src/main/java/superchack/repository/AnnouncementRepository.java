package superchack.repository;

import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import superchack.entity.Announcement;
import java.util.List;

public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Announcement a where a.id = :id")
    Optional<Announcement> findForChange(long id);

    List<Announcement> findAllByOrderByCreatedAtDescIdDesc();
}
