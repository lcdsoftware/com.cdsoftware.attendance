package com.cdsoftware.lirion.attendance.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.cdsoftware.lirion.attendance.model.MHR_AttendanceLine;

class ImportAttendanceFromAttachmentBioadminTest {

	private ImportAttendanceFromAttachmentBioadmin process;

	@BeforeEach
	void setUp() {
		process = new ImportAttendanceFromAttachmentBioadmin();
	}

	@Test
	void shouldNormalizeQuotedSpanishAmPmValue() {
		assertThat(process.normalizeCsvValue("  \"7:48:11 a. m.\"  "))
				.isEqualTo("7:48:11 AM");
		assertThat(process.normalizeCsvValue("4:03:28 p.m."))
				.isEqualTo("4:03:28 PM");
	}

	@Test
	void shouldKeepNullCsvValueAsNull() {
		assertThat(process.normalizeCsvValue(null)).isNull();
	}

	@Test
	void shouldNormalizeEmployeeCodeForGrouping() {
		assertThat(process.normalizeEmployeeCode("  AB-10-93 "))
				.isEqualTo("ab1093");
		assertThat(process.normalizeEmployeeCode("\"1093\""))
				.isEqualTo("1093");
	}

	@Test
	void shouldParseSupportedDateFormats() throws Exception {
		assertDate(process.parseDateWithFallbacks("11/08/2026 08:41:27"), 2026, Calendar.AUGUST, 11, 8, 41, 27);
		assertDate(process.parseDateWithFallbacks("2026-08-11 17:22"), 2026, Calendar.AUGUST, 11, 17, 22, 0);
		assertDate(process.parseDateWithFallbacks("11/08/2026 4:03:28 PM"), 2026, Calendar.AUGUST, 11, 16, 3, 28);
	}

	@Test
	void shouldRejectEmptyOrInvalidDate() {
		assertThatThrownBy(() -> process.parseDateWithFallbacks("  "))
				.isInstanceOf(ParseException.class)
				.hasMessageContaining("Fecha vacía");
		assertThatThrownBy(() -> process.parseDateWithFallbacks("31/02/2026 08:00"))
				.isInstanceOf(ParseException.class);
	}

	@Test
	void shouldParseSupportedHourFormats() throws Exception {
		assertHour(process.parseHourWithFallbacks("08:41"), 8, 41, 0);
		assertHour(process.parseHourWithFallbacks("8:41:27"), 8, 41, 27);
		assertHour(process.parseHourWithFallbacks("7:48:11 a. m."), 7, 48, 11);
		assertHour(process.parseHourWithFallbacks("4:03:28 p.m."), 16, 3, 28);
	}

	@Test
	void shouldReturnNullForEmptyOptionalHour() throws Exception {
		assertThat(process.parseHourWithFallbacks(null)).isNull();
		assertThat(process.parseHourWithFallbacks("  ")).isNull();
	}

	@Test
	void shouldRejectInvalidHour() {
		assertThatThrownBy(() -> process.parseHourWithFallbacks("25:10:00"))
				.isInstanceOf(ParseException.class);
	}

	@Test
	void shouldRejectFileWithoutValidAttendanceLines() {
		assertThatThrownBy(() -> process.ensureHasImportedLines(
				Collections.emptyList(), new java.io.File("empty-attendance.csv")))
				.isInstanceOf(org.adempiere.exceptions.AdempiereException.class)
				.hasMessageContaining("No se encontraron líneas válidas")
				.hasMessageContaining("empty-attendance.csv");
	}

	@Test
	void shouldUseStrictNonLenientDateFormat() {
		SimpleDateFormat format = process.buildStrictDateFormat("dd/MM/yyyy HH:mm");

		assertThat(format.isLenient()).isFalse();
		assertThat(format.toPattern()).isEqualTo("dd/MM/yyyy HH:mm");
	}

	@Test
	void shouldNormalizeTimeFieldToReferenceDate() {
		Timestamp result = process.formatTimeField(Timestamp.valueOf("2026-08-11 17:22:04.987"));

		assertThat(result).isEqualTo(Timestamp.valueOf("1970-01-01 17:22:04"));
	}

	@Test
	void shouldExtractAttendanceDateAtMidnight() {
		Date result = ImportAttendanceFromAttachmentBioadmin.extraerFecha(
				Timestamp.valueOf("2026-08-11 17:22:04"), new SimpleDateFormat("yyyy-MM-dd", Locale.US));

		assertDate(result, 2026, Calendar.AUGUST, 11, 0, 0, 0);
	}

	@Test
	void shouldCalculateWorkedHoursWithTwoDecimalRounding() {
		assertThat(process.calculateHoursBetween(
				Timestamp.valueOf("1970-01-01 08:00:00"),
				Timestamp.valueOf("1970-01-01 16:30:00")))
				.isEqualByComparingTo("8.50");
		assertThat(process.calculateHoursBetween(
				Timestamp.valueOf("1970-01-01 08:00:00"),
				Timestamp.valueOf("1970-01-01 08:01:00")))
				.isEqualByComparingTo("0.02");
	}

	@Test
	void shouldReturnZeroForMissingOrReversedHours() {
		Timestamp eight = Timestamp.valueOf("1970-01-01 08:00:00");
		Timestamp nine = Timestamp.valueOf("1970-01-01 09:00:00");

		assertThat(process.calculateHoursBetween(null, nine)).isEqualByComparingTo(BigDecimal.ZERO);
		assertThat(process.calculateHoursBetween(eight, null)).isEqualByComparingTo(BigDecimal.ZERO);
		assertThat(process.calculateHoursBetween(nine, eight)).isEqualByComparingTo(BigDecimal.ZERO);
		assertThat(process.calculateHoursBetween(eight, eight)).isEqualByComparingTo(BigDecimal.ZERO);
	}

	@Test
	void shouldKeepAnIntermediateMarkForFutureImports() {
		MHR_AttendanceLine line = mock(MHR_AttendanceLine.class);
		when(line.getTime1()).thenReturn(Timestamp.valueOf("1970-01-01 08:00:00"));
		when(line.getTime2()).thenReturn(Timestamp.valueOf("1970-01-01 12:00:00"));
		when(line.getTime4()).thenReturn(Timestamp.valueOf("1970-01-01 17:00:00"));

		process.recalculateCollapsedHours(line);

		verify(line, never()).setTime2(null);
		verify(line, never()).setTime3(null);
		verify(line).setQtyOfHours1(BigDecimal.valueOf(9).setScale(2));
		verify(line).setQtyOfHours2(argThat(value -> value.compareTo(BigDecimal.ZERO) == 0));
		verify(line).setTotalQtyOfHours(BigDecimal.valueOf(9).setScale(2));
	}

	@Test
	void shouldRecalculateTwoWorkedIntervals() {
		MHR_AttendanceLine line = mock(MHR_AttendanceLine.class);
		when(line.getTime1()).thenReturn(Timestamp.valueOf("1970-01-01 08:00:00"));
		when(line.getTime2()).thenReturn(Timestamp.valueOf("1970-01-01 12:00:00"));
		when(line.getTime3()).thenReturn(Timestamp.valueOf("1970-01-01 13:00:00"));
		when(line.getTime4()).thenReturn(Timestamp.valueOf("1970-01-01 17:00:00"));

		process.recalculateCollapsedHours(line);

		verify(line).setQtyOfHours1(BigDecimal.valueOf(4).setScale(2));
		verify(line).setQtyOfHours2(BigDecimal.valueOf(4).setScale(2));
		verify(line).setTotalQtyOfHours(BigDecimal.valueOf(8).setScale(2));
	}

	@Test
	void shouldCombineAttendanceDateAndClockTime() {
		LocalDateTime result = process.prepareTime(
				Timestamp.valueOf("2026-08-11 00:00:00"),
				Timestamp.valueOf("1970-01-01 17:22:04"));

		assertThat(result).isEqualTo(LocalDateTime.of(2026, 8, 11, 17, 22));
		assertThat(process.prepareTime(null, Timestamp.valueOf("1970-01-01 08:00:00"))).isNull();
		assertThat(process.prepareTime(Timestamp.valueOf("2026-08-11 00:00:00"), null)).isNull();
	}

	private static void assertDate(Date value, int year, int month, int day, int hour, int minute, int second) {
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(value);
		assertThat(calendar.get(Calendar.YEAR)).isEqualTo(year);
		assertThat(calendar.get(Calendar.MONTH)).isEqualTo(month);
		assertThat(calendar.get(Calendar.DAY_OF_MONTH)).isEqualTo(day);
		assertThat(calendar.get(Calendar.HOUR_OF_DAY)).isEqualTo(hour);
		assertThat(calendar.get(Calendar.MINUTE)).isEqualTo(minute);
		assertThat(calendar.get(Calendar.SECOND)).isEqualTo(second);
	}

	private static void assertHour(Date value, int hour, int minute, int second) {
		Calendar calendar = Calendar.getInstance();
		calendar.setTime(value);
		assertThat(calendar.get(Calendar.HOUR_OF_DAY)).isEqualTo(hour);
		assertThat(calendar.get(Calendar.MINUTE)).isEqualTo(minute);
		assertThat(calendar.get(Calendar.SECOND)).isEqualTo(second);
	}
}
