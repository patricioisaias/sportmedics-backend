package cl.sportmedics.common.util;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

public final class CsvUtils {

    private static final String UTF8_BOM = "\uFEFF";
    private static final String DELIMITER = ";";

    private CsvUtils() {
    }

    public static byte[] buildCsvBytes(List<String> headers, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append(UTF8_BOM);
        sb.append(joinRow(headers)).append("\r\n");
        for (List<String> row : rows) {
            sb.append(joinRow(row)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String joinRow(List<String> cells) {
        return cells.stream()
                .map(CsvUtils::escapeCell)
                .collect(Collectors.joining(DELIMITER));
    }

    private static String escapeCell(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = value.replace("\r", " ").replace("\n", " ");
        boolean needsQuotes = sanitized.contains(DELIMITER)
                || sanitized.contains("\"")
                || sanitized.contains(",");
        String escaped = sanitized.replace("\"", "\"\"");
        return needsQuotes ? "\"" + escaped + "\"" : escaped;
    }
}
