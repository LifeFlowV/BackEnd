package br.com.lifeflow.google;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.lifeflow.AbstractIntegrationTest;
import tools.jackson.databind.node.ObjectNode;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.ResultActions;

class GoogleSyncIntegrationTest extends AbstractIntegrationTest {

    private static final FakeGoogle GOOGLE = new FakeGoogle();

    @DynamicPropertySource
    static void google(DynamicPropertyRegistry registry) {
        registry.add("lifeflow.google.client-id", () -> "cliente-teste");
        registry.add("lifeflow.google.client-secret", () -> "segredo-teste");
        registry.add("lifeflow.app.base-url", () -> "http://app.teste");
        registry.add("lifeflow.google.token-url", () -> GOOGLE.url("/token"));
        registry.add("lifeflow.google.revoke-url", () -> GOOGLE.url("/revoke"));
        registry.add("lifeflow.google.api-url", () -> GOOGLE.url("/calendar/v3"));
    }

    private final LocalDate today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    private final LocalDate soon = today.plusDays(3);

    @BeforeEach
    void cleanGoogle() {
        GOOGLE.reset();
    }

    private void connect(MockHttpSession s) throws Exception {
        String url = JsonPath.read(postAs(s, "/api/google/connect", null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.url");
        String state = url.replaceAll(".*[?&]state=([^&]+).*", "$1");
        assertThat(callback(s, "code=ok&state=" + state)).isEqualTo("http://app.teste/configuracoes?google=conectado");
    }

    private String callback(MockHttpSession s, String query) throws Exception {
        return getAs(s, "/api/google/callback?" + query).andExpect(status().isFound()).andReturn().getResponse().getRedirectedUrl();
    }

    private MockHttpSession connected() throws Exception {
        MockHttpSession s = newUserSession();
        connect(s);
        return s;
    }

    private ResultActions sync(MockHttpSession s) throws Exception {
        return postAs(s, "/api/google/sync", null).andExpect(status().isOk()).andExpect(jsonPath("$.failed").value(0));
    }

    private void assertNothingChanges(MockHttpSession s) throws Exception {
        GOOGLE.writes.clear();
        sync(s).andExpect(jsonPath("$.imported").value(0)).andExpect(jsonPath("$.sent").value(0))
                .andExpect(jsonPath("$.updated").value(0)).andExpect(jsonPath("$.removed").value(0));
        assertThat(GOOGLE.writes).isEmpty();
    }

    private Map<String, Object> timed(String title, LocalDate date, String start, String end) {
        return Map.of("title", title, "date", date.toString(), "allDay", false, "startTime", start, "endTime", end);
    }

    private String create(MockHttpSession s, Map<String, Object> body) throws Exception {
        return idOf(postAs(s, "/api/events", body).andExpect(status().isCreated()));
    }

    private List<Map<String, Object>> appEvents(MockHttpSession s) throws Exception {
        return JsonPath.read(getAs(s, "/api/events").andReturn().getResponse().getContentAsString(), "$");
    }

    private Map<String, Object> appEvent(MockHttpSession s, String title) throws Exception {
        return appEvents(s).stream().filter(e -> title.equals(e.get("title"))).findFirst()
                .orElseThrow(() -> new AssertionError("Sem compromisso no app: " + title));
    }

    @Test
    void conectarExigeOMesmoPedidoEGuardaOTokenFechado() throws Exception {
        MockHttpSession s = newUserSession();
        getAs(s, "/api/google/status").andExpect(jsonPath("$.available").value(true)).andExpect(jsonPath("$.connected").value(false));

        String url = JsonPath.read(postAs(s, "/api/google/connect", null).andReturn().getResponse().getContentAsString(), "$.url");
        assertThat(url).contains("client_id=cliente-teste", "access_type=offline",
                "redirect_uri=http%3A%2F%2Fapp.teste%2Fapi%2Fgoogle%2Fcallback", "calendar.events");
        assertThat(callback(s, "code=ok&state=outro")).endsWith("google=erro");
        getAs(s, "/api/google/status").andExpect(jsonPath("$.connected").value(false));

        connect(s);
        getAs(s, "/api/google/status").andExpect(jsonPath("$.connected").value(true)).andExpect(jsonPath("$.email").value(FakeGoogle.EMAIL));
        String export = getAs(s, "/api/user-data/export").andReturn().getResponse().getContentAsString();
        assertThat(export).doesNotContain("refresh-secreto").doesNotContain("google_connection");

        deleteAs(s, "/api/google/connection").andExpect(status().isNoContent());
        assertThat(GOOGLE.revoked).containsExactly("refresh-secreto");
        getAs(s, "/api/google/status").andExpect(jsonPath("$.connected").value(false));
        postAs(s, "/api/google/sync", null).andExpect(status().isUnprocessableContent());
    }

    @Test
    void semMarcarAAgendaNaoConecta() throws Exception {
        MockHttpSession s = newUserSession();
        GOOGLE.grantedScope = "openid";
        String url = JsonPath.read(postAs(s, "/api/google/connect", null).andReturn().getResponse().getContentAsString(), "$.url");
        assertThat(callback(s, "code=ok&state=" + url.replaceAll(".*[?&]state=([^&]+).*", "$1"))).endsWith("google=sem-permissao");
        getAs(s, "/api/google/status").andExpect(jsonPath("$.connected").value(false));
    }

    @Test
    void levaDoisLadosUmaVezSo() throws Exception {
        MockHttpSession s = connected();
        create(s, timed("Dentista", soon, "09:00", "10:00"));
        create(s, Map.of("title", "Feriado em casa", "date", soon.toString(), "allDay", true));
        GOOGLE.add("reuniao1", "Reunião", soon, "14:00", "15:30").put("location", "Sala 2");
        GOOGLE.add("viagem1", "Viagem", soon, null, null).putObject("end").put("date", soon.plusDays(4).toString());
        GOOGLE.pageSize = 1;

        sync(s).andExpect(jsonPath("$.imported").value(2)).andExpect(jsonPath("$.sent").value(2)).andExpect(jsonPath("$.pending").value(false));

        assertThat(GOOGLE.active()).hasSize(4);
        assertThat(GOOGLE.titled("Dentista").path("start").path("dateTime").asString()).isEqualTo(soon + "T09:00:00-03:00");
        assertThat(GOOGLE.titled("Feriado em casa").path("end").path("date").asString()).isEqualTo(soon.plusDays(1).toString());
        assertThat(appEvent(s, "Reunião")).containsEntry("startTime", "14:00:00").containsEntry("endTime", "15:30:00")
                .containsEntry("location", "Sala 2");
        assertThat((String) appEvent(s, "Viagem").get("notes")).contains("vai até");
        assertThat(appEvents(s)).hasSize(4);
        assertNothingChanges(s);
    }

    @Test
    void cadaLadoMudaOQueFoiMudadoNoOutro() throws Exception {
        MockHttpSession s = connected();
        ObjectNode meeting = GOOGLE.add("reuniao1", "Reunião", soon, "14:00", "15:00");
        meeting.put("description", "<p>Pauta<br>Item 1</p>");
        sync(s);
        String id = (String) appEvent(s, "Reunião").get("id");
        assertThat((String) appEvent(s, "Reunião").get("description")).isEqualTo("Pauta\nItem 1");

        // No app muda o horário; no Google muda o título.
        putAs(s, "/api/events/" + id, Map.of("title", "Reunião", "description", "Pauta\nItem 1", "date", soon.toString(),
                "allDay", false, "startTime", "16:00", "endTime", "17:00")).andExpect(status().isOk());
        meeting.put("summary", "Reunião geral");
        sync(s);

        assertThat(meeting.path("start").path("dateTime").asString()).isEqualTo(soon + "T16:00:00-03:00");
        assertThat(meeting.path("summary").asString()).isEqualTo("Reunião geral");
        // O que não mudou no app continua como o Google tinha.
        assertThat(meeting.path("description").asString()).isEqualTo("<p>Pauta<br>Item 1</p>");
        assertThat(appEvent(s, "Reunião geral")).containsEntry("startTime", "16:00:00");
        assertNothingChanges(s);

        // Vira dia inteiro no Google.
        meeting.putObject("start").put("date", soon.plusDays(1).toString());
        meeting.putObject("end").put("date", soon.plusDays(2).toString());
        sync(s);
        assertThat(appEvent(s, "Reunião geral")).containsEntry("allDay", true).containsEntry("date", soon.plusDays(1).toString());
        assertNothingChanges(s);
    }

    @Test
    void apagarDeUmLadoApagaDoOutroMasNaoLevaOsCustos() throws Exception {
        MockHttpSession s = connected();
        String mine = create(s, timed("Dentista", soon, "09:00", "10:00"));
        GOOGLE.add("show1", "Show", soon, "20:00", "22:00");
        GOOGLE.add("festa1", "Festa", soon, "18:00", "19:00");
        sync(s);
        String party = (String) appEvent(s, "Festa").get("id");
        postAs(s, "/api/events/" + party + "/plan/items", Map.of("description", "Presente", "amount", 50)).andExpect(status().isCreated());

        deleteAs(s, "/api/events/" + mine).andExpect(status().isNoContent());
        GOOGLE.events.get("show1").put("status", "cancelled");
        GOOGLE.events.get("festa1").put("status", "cancelled");
        sync(s).andExpect(jsonPath("$.removed").value(2));

        assertThat(GOOGLE.active()).isEmpty();
        assertThat(appEvents(s)).extracting(e -> e.get("title")).containsExactly("Festa");
        assertNothingChanges(s);
    }

    @Test
    void seAListaDoGoogleFalharNadaEApagado() throws Exception {
        MockHttpSession s = connected();
        GOOGLE.add("show1", "Show", soon, "20:00", "22:00");
        sync(s);
        GOOGLE.listBroken = true;

        postAs(s, "/api/google/sync", null).andExpect(status().isUnprocessableContent());

        assertThat(appEvents(s)).hasSize(1);
        getAs(s, "/api/google/status").andExpect(jsonPath("$.error").exists()).andExpect(jsonPath("$.needsReconnect").value(false));
    }

    @Test
    void acessoVencidoPedeParaConectarDeNovo() throws Exception {
        MockHttpSession s = connected();
        GOOGLE.accessExpired = true;

        postAs(s, "/api/google/sync", null).andExpect(status().isUnprocessableContent());

        getAs(s, "/api/google/status").andExpect(jsonPath("$.connected").value(true)).andExpect(jsonPath("$.needsReconnect").value(true));
    }

    @Test
    void cadaDataDeUmaSerieVaiParaOGoogleEVoltaSozinha() throws Exception {
        MockHttpSession s = connected();
        LocalDate last = soon.plusWeeks(3);
        create(s, Map.of("title", "Aula", "date", soon.toString(), "allDay", false, "startTime", "19:00", "endTime", "20:00",
                "recurrence", Map.of("frequency", "WEEKLY", "until", last.toString())));
        sync(s).andExpect(jsonPath("$.sent").value(4));
        assertThat(GOOGLE.active()).hasSize(4);
        assertNothingChanges(s);

        ObjectNode second = on(soon.plusWeeks(1));
        ObjectNode third = on(soon.plusWeeks(2));
        second.put("status", "cancelled");
        third.put("summary", "Aula de reposição");
        sync(s).andExpect(jsonPath("$.removed").value(1)).andExpect(jsonPath("$.updated").value(1));

        assertThat(appEvent(s, "Aula de reposição")).containsEntry("date", soon.plusWeeks(2).toString()).containsEntry("recurrence", null);
        String calendar = getAs(s, "/api/calendar?from=" + soon + "&to=" + last).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<String>>read(calendar, "$..title")).containsExactlyInAnyOrder("Aula", "Aula", "Aula de reposição");
        assertNothingChanges(s);
    }

    private ObjectNode on(LocalDate date) {
        return GOOGLE.active().stream().filter(e -> e.path("start").path("dateTime").asString().startsWith(date.toString()))
                .findFirst().orElseThrow();
    }

    @Test
    void conviteDeOutraPessoaNaoEAlteradoNemApagado() throws Exception {
        MockHttpSession s = connected();
        ObjectNode invite = GOOGLE.add("convite1", "Casamento", soon, "18:00", "23:00");
        invite.putObject("organizer").put("email", "outra@exemplo.com");
        sync(s);
        String id = (String) appEvent(s, "Casamento").get("id");

        putAs(s, "/api/events/" + id, timed("Casamento da Bia", soon, "17:00", "23:00")).andExpect(status().isOk());
        GOOGLE.writes.clear();
        sync(s);
        assertThat(appEvent(s, "Casamento")).containsEntry("startTime", "18:00:00");

        deleteAs(s, "/api/events/" + id).andExpect(status().isNoContent());
        sync(s).andExpect(jsonPath("$.imported").value(0));
        assertThat(GOOGLE.writes).isEmpty();
        assertThat(appEvents(s)).isEmpty();
    }

    @Test
    void reconectarNaoDuplicaNemApagaNoGoogle() throws Exception {
        MockHttpSession s = connected();
        String mine = create(s, timed("Dentista", soon, "09:00", "10:00"));
        GOOGLE.add("show1", "Show", soon, "20:00", "22:00");
        sync(s);
        deleteAs(s, "/api/google/connection").andExpect(status().isNoContent());
        deleteAs(s, "/api/events/" + mine).andExpect(status().isNoContent());

        connect(s);
        assertNothingChanges(s);

        assertThat(GOOGLE.active()).hasSize(2);
        assertThat(appEvents(s)).hasSize(1);
    }

    @Test
    void canceladoNoAppSaiDoGoogleEVoltaQuandoReativado() throws Exception {
        MockHttpSession s = connected();
        String id = create(s, timed("Dentista", soon, "09:00", "10:00"));
        sync(s);

        postAs(s, "/api/events/" + id + "/status", Map.of("status", "CANCELED")).andExpect(status().isOk());
        sync(s).andExpect(jsonPath("$.removed").value(1));
        assertThat(GOOGLE.active()).isEmpty();
        assertThat(appEvents(s)).hasSize(1);

        postAs(s, "/api/events/" + id + "/status", Map.of("status", "SCHEDULED")).andExpect(status().isOk());
        sync(s).andExpect(jsonPath("$.sent").value(1));
        assertThat(GOOGLE.active()).hasSize(1);
        assertNothingChanges(s);
    }

    @Test
    void excluirAContaRetiraOAcesso() throws Exception {
        MockHttpSession s = connected();
        create(s, timed("Dentista", soon, "09:00", "10:00"));
        sync(s);

        postAs(s, "/api/user-data/delete", Map.of("password", "senhaSegura1")).andExpect(status().isNoContent());

        assertThat(GOOGLE.revoked).containsExactly("refresh-secreto");
    }
}
