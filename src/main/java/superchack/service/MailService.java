package superchack.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class MailService {
    private final JavaMailSender sender;
    private final String from;
    private final String baseUrl;

    public MailService(JavaMailSender sender,
                       @Value("${dormhub.mail-from:${spring.mail.username:}}") String from,
                       @Value("${dormhub.public-url}") String baseUrl) {
        this.sender = sender;
        this.from = from;
        this.baseUrl = baseUrl;
    }

    public void sendInvite(String to) {
        if (from == null || from.isBlank()) return;   // почта не настроена
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            m.setFrom(from);
            m.setTo(to);
            m.setSubject("Приглашение на проживание в общежитии");
            m.setText("Здравствуйте!\n\nВас пригласили на проживание в общежитии. "
                    + "Войдите в личный кабинет и подтвердите приглашение:\n" + baseUrl);
            sender.send(m);
        } catch (org.springframework.mail.MailException e) {
            log.warn("SMTP не принял уведомление о приглашении ({})", e.getClass().getSimpleName());
        }
    }
}