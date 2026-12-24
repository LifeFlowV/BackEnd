package br.com.lifeflow.security;

import jakarta.servlet.http.HttpServletRequest;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * De onde veio o pedido, para os limites contra abuso.
 *
 * <p>{@code client} é o primeiro endereço do X-Forwarded-For. Pelo site, a Vercel escreve ali o endereço real da
 * pessoa; quem chama o servidor direto pode inventar o que quiser. {@code network} é o CF-Connecting-IP, que a borda
 * do provedor (Cloudflare, na frente do Render) escreve por cima do que o cliente mandar: é quem de fato conectou
 * (pelo site, um servidor da Vercel, compartilhado por várias pessoas). Por isso o limite por cliente é apertado e o
 * limite por rede é folgado, e nenhum dos dois sozinho basta.
 */
public record RequestOrigin(String client, String network) {

    public static RequestOrigin of(HttpServletRequest request) {
        String client = normalize(request.getRemoteAddr());
        String edge = request.getHeader("CF-Connecting-IP");
        return new RequestOrigin(client, edge == null || edge.isBlank() ? client : normalize(edge));
    }

    /** Em IPv6 uma pessoa costuma ter um bloco /64 inteiro: trocar de endereço dentro dele não muda a contagem. */
    static String normalize(String address) {
        if (address == null) return "";
        String value = address.trim();
        if (value.indexOf(':') < 0) return value.length() > 64 ? value.substring(0, 64) : value;
        // só caracteres de IPv6, para o InetAddress nunca tentar resolver um nome
        if (value.length() > 64 || !value.matches("[0-9A-Fa-f:.\\[\\]]+")) return "?";
        try {
            InetAddress parsed = InetAddress.getByName(value);
            if (!(parsed instanceof Inet6Address)) return parsed.getHostAddress();
            return HexFormat.of().formatHex(Arrays.copyOf(parsed.getAddress(), 8)) + "/64";
        } catch (UnknownHostException e) {
            return "?";
        }
    }
}
