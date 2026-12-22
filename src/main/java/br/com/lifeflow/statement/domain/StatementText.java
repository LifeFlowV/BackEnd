package br.com.lifeflow.statement.domain;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Comparação de descrições: bancos variam acentos, caixa, datas e números de documento na mesma compra. */
public final class StatementText {

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NOT_LETTERS = Pattern.compile("[^a-z]+");
    /** Palavras que aparecem em quase toda linha de extrato e não identificam ninguém. */
    private static final Set<String> GENERIC = Set.of("pagamento", "compra", "debito", "credito", "transferencia", "enviado",
            "recebido", "enviada", "recebida", "pago", "conta", "banco", "cartao");

    private StatementText() { }

    public static String normalize(String description) {
        String plain = MARKS.matcher(Normalizer.normalize(description, Normalizer.Form.NFD)).replaceAll("");
        return NOT_LETTERS.matcher(plain.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    /** Há uma palavra significativa (4 letras ou mais) nas duas descrições? */
    public static boolean similar(String a, String b) {
        Set<String> words = words(a);
        return words(b).stream().anyMatch(words::contains);
    }

    /** O extrato costuma acrescentar texto ("Compra no débito - Padaria Estrela"): vale se traz todas as palavras do lançamento. */
    public static boolean covers(String statementLine, String known) {
        Set<String> words = words(known);
        return !words.isEmpty() && words(statementLine).containsAll(words);
    }

    private static Set<String> words(String description) {
        return Arrays.stream(normalize(description).split(" "))
                .filter(w -> w.length() >= 4 && !GENERIC.contains(w)).collect(Collectors.toSet());
    }
}
