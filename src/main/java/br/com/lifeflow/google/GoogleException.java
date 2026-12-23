package br.com.lifeflow.google;

/** Recusa do Google. {@code reason} é o motivo que ele informa (invalid_grant, accessNotConfigured, rateLimitExceeded…). */
class GoogleException extends RuntimeException {

    private final int status;
    private final String reason;

    GoogleException(int status, String reason, Throwable cause) {
        super("Google respondeu " + status + " " + reason, cause);
        this.status = status;
        this.reason = reason == null ? "" : reason;
    }

    int status() { return status; }

    String reason() { return reason; }

    /** O acesso dado pela pessoa venceu ou foi retirado. */
    boolean accessLost() {
        return status == 401 || "invalid_grant".equals(reason) || "insufficientPermissions".equals(reason);
    }

    /** Falha que atinge a sincronização toda, e não só um compromisso. */
    boolean stopsEverything() {
        return accessLost() || status == 0 || status == 429 || status >= 500 || "accessNotConfigured".equals(reason)
                || reason.toLowerCase(java.util.Locale.ROOT).contains("ratelimit") || reason.contains("quota");
    }

    String userMessage() {
        if (accessLost()) return "O acesso ao Google venceu ou foi retirado. Conecte de novo.";
        if ("accessNotConfigured".equals(reason)) return "A API do Google Agenda não está ativada no projeto do Google Cloud.";
        if (status == 429 || status == 403) return "O Google pediu uma pausa. Tente de novo em alguns minutos.";
        return "Não foi possível falar com o Google agora. Tente de novo em alguns minutos.";
    }
}
