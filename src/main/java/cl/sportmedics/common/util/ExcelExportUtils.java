package cl.sportmedics.common.util;

import cl.sportmedics.common.enums.ExpenseCategory;
import cl.sportmedics.common.enums.MembershipStatus;
import cl.sportmedics.common.enums.PaymentMethod;
import cl.sportmedics.common.enums.PaymentStatus;
import cl.sportmedics.common.enums.PaymentType;
import cl.sportmedics.common.enums.StudentOperationalFilter;
import cl.sportmedics.common.enums.StudentStatus;
import org.dhatim.fastexcel.BorderStyle;
import org.dhatim.fastexcel.Workbook;
import org.dhatim.fastexcel.Worksheet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class ExcelExportUtils {

    public static final String XLSX_MEDIA_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static final String HEADER_BG = "047857";
    private static final String HEADER_FG = "FFFFFF";
    private static final String ZEBRA_BG = "F8FAFC";
    private static final String CLP_FORMAT = "\"$\"#,##0";
    private static final String DATE_FORMAT = "dd/mm/yyyy";
    private static final String DATETIME_FORMAT = "dd/mm/yyyy hh:mm";

    private ExcelExportUtils() {
    }

    public record ColumnSpec(String header, double width) {
    }

    public sealed interface CellVal permits TextVal, MoneyVal, IntVal, DateVal, DateTimeVal {
    }

    public record TextVal(String value) implements CellVal {
    }

    public record MoneyVal(BigDecimal value) implements CellVal {
    }

    public record IntVal(Long value) implements CellVal {
    }

    public record DateVal(LocalDate value) implements CellVal {
    }

    public record DateTimeVal(LocalDateTime value) implements CellVal {
    }

    public static CellVal text(String value) {
        return new TextVal(value != null ? value : "");
    }

    public static CellVal money(BigDecimal value) {
        return new MoneyVal(value);
    }

    public static CellVal integer(Long value) {
        return new IntVal(value);
    }

    public static CellVal date(LocalDate value) {
        return new DateVal(value);
    }

    public static CellVal dateTime(LocalDateTime value) {
        return new DateTimeVal(value);
    }

    public static byte[] buildWorkbook(String sheetName, List<ColumnSpec> columns, List<List<CellVal>> rows) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            try (Workbook wb = new Workbook(out, "Sportmedics Gestión", "1.0")) {
                Worksheet ws = wb.newWorksheet(sheetName);
                ws.freezePane(0, 1);

                for (int c = 0; c < columns.size(); c++) {
                    ColumnSpec spec = columns.get(c);
                    ws.width(c, spec.width());
                    ws.value(0, c, spec.header());
                    ws.style(0, c)
                            .bold()
                            .fontColor(HEADER_FG)
                            .fillColor(HEADER_BG)
                            .borderStyle(BorderStyle.THIN)
                            .borderColor("065F46")
                            .set();
                }

                for (int r = 0; r < rows.size(); r++) {
                    int excelRow = r + 1;
                    boolean zebra = r % 2 == 1;
                    List<CellVal> row = rows.get(r);

                    for (int c = 0; c < row.size(); c++) {
                        CellVal cell = row.get(c);
                        switch (cell) {
                            case TextVal tv -> {
                                ws.value(excelRow, c, tv.value());
                                if (zebra) {
                                    ws.style(excelRow, c).fillColor(ZEBRA_BG).set();
                                }
                            }
                            case MoneyVal mv -> {
                                if (mv.value() != null) {
                                    ws.value(excelRow, c, mv.value());
                                    var style = ws.style(excelRow, c).format(CLP_FORMAT);
                                    if (zebra) style.fillColor(ZEBRA_BG);
                                    style.set();
                                } else if (zebra) {
                                    ws.style(excelRow, c).fillColor(ZEBRA_BG).set();
                                }
                            }
                            case IntVal iv -> {
                                if (iv.value() != null) {
                                    ws.value(excelRow, c, iv.value());
                                }
                                if (zebra) {
                                    ws.style(excelRow, c).fillColor(ZEBRA_BG).set();
                                }
                            }
                            case DateVal dv -> {
                                if (dv.value() != null) {
                                    ws.value(excelRow, c, dv.value());
                                    var style = ws.style(excelRow, c).format(DATE_FORMAT);
                                    if (zebra) style.fillColor(ZEBRA_BG);
                                    style.set();
                                } else if (zebra) {
                                    ws.style(excelRow, c).fillColor(ZEBRA_BG).set();
                                }
                            }
                            case DateTimeVal dtv -> {
                                if (dtv.value() != null) {
                                    ws.value(excelRow, c, dtv.value());
                                    var style = ws.style(excelRow, c).format(DATETIME_FORMAT);
                                    if (zebra) style.fillColor(ZEBRA_BG);
                                    style.set();
                                } else if (zebra) {
                                    ws.style(excelRow, c).fillColor(ZEBRA_BG).set();
                                }
                            }
                        }
                    }
                }
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("Error generando archivo Excel", e);
        }
    }

    public static String studentStatusLabel(StudentStatus status) {
        return switch (status) {
            case ACTIVE -> "Activo";
            case INACTIVE -> "Inactivo";
            case SUSPENDED -> "Suspendido";
        };
    }

    public static String membershipStatusLabel(MembershipStatus status) {
        return switch (status) {
            case ACTIVE -> "Vigente";
            case EXPIRED -> "Vencida";
            case CANCELLED -> "Cancelada";
        };
    }

    public static String paymentTypeLabel(PaymentType type) {
        return switch (type) {
            case MEMBERSHIP -> "Mensualidad";
            case DAILY_PASS -> "Pase diario";
        };
    }

    public static String paymentStatusLabel(PaymentStatus status) {
        return switch (status) {
            case VALID -> "Válido";
            case VOIDED -> "Anulado";
        };
    }

    public static String paymentMethodLabel(PaymentMethod method) {
        return switch (method) {
            case BANK_TRANSFER -> "Transferencia";
            case CASH -> "Efectivo";
            case CARD -> "Tarjeta";
            case OTHER -> "Otro";
        };
    }

    public static String expenseCategoryLabel(ExpenseCategory category) {
        return switch (category) {
            case RENT -> "Arriendo";
            case UTILITIES -> "Servicios básicos";
            case EQUIPMENT -> "Equipamiento";
            case MAINTENANCE -> "Mantención";
            case SALARIES -> "Sueldos";
            case OTHER -> "Otros";
        };
    }

    public static String filterSlug(StudentOperationalFilter filter) {
        if (filter == null) return "";
        return switch (filter) {
            case EXPIRING -> "-por-vencer";
            case PENDING_BALANCE -> "-saldo-pendiente";
            case EXPIRED -> "-vencidos";
            case NO_MEMBERSHIP -> "-sin-membresia";
        };
    }
}
