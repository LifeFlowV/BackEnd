package br.com.lifeflow.reminder;

import br.com.lifeflow.reminder.dto.ReminderDtos.DismissRequest;
import br.com.lifeflow.reminder.dto.ReminderDtos.Reminders;
import br.com.lifeflow.reminder.dto.ReminderDtos.Settings;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reminders")
public class ReminderController {
    private final ReminderService service;

    public ReminderController(ReminderService service) { this.service = service; }

    @GetMapping
    public Reminders list(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "0") int ahead) {
        return service.list(user.getId(), ahead);
    }

    @GetMapping("/settings")
    public Settings settings(@AuthenticationPrincipal AuthUser user) {
        return service.settings(user.getId());
    }

    @PutMapping("/settings")
    public Settings save(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody Settings request) {
        return service.save(user.getId(), request);
    }

    @PostMapping("/dismissals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody DismissRequest request) {
        service.dismiss(user.getId(), request.keys());
    }

    @DeleteMapping("/dismissals")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restore(@AuthenticationPrincipal AuthUser user) {
        service.restore(user.getId());
    }
}
