package br.com.lifeflow.calendar;

import br.com.lifeflow.calendar.dto.CalendarItem;
import br.com.lifeflow.security.AuthUser;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/calendar")
public class CalendarController {

    private static final long MAX_DAYS = 400;
    private final CalendarService service;

    public CalendarController(CalendarService service) {
        this.service = service;
    }

    @GetMapping
    public List<CalendarItem> items(@AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from, @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to,
            @RequestParam(required = false) String types, @RequestParam(required = false) UUID categoryId, @RequestParam(required = false) String status) {
        if (to.isBefore(from) || to.toEpochDay() - from.toEpochDay() > MAX_DAYS) {
            throw new br.com.lifeflow.common.exception.BusinessRuleException("Intervalo inválido (máximo de " + MAX_DAYS + " dias).", "to");
        }
        Set<String> typeSet = types == null || types.isBlank() ? null
                : Arrays.stream(types.split(",")).map(String::trim).map(String::toUpperCase).filter(CalendarService.ALL_TYPES::contains).collect(Collectors.toSet());
        return service.items(user.getId(), from, to, typeSet, categoryId, status);
    }
}
