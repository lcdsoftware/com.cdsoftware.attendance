package com.cdsoftware.lirion.attendance.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.cdsoftware.lirion.attendance.model.MHR_Attendance;

class AttendanceImportContextTest {

	@Test
	void shouldNotCreateHeaderWhenAllLinesUpdateExistingAttendance() {
		AtomicInteger factoryCalls = new AtomicInteger();
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(() -> {
			factoryCalls.incrementAndGet();
			return mock(MHR_Attendance.class);
		});

		context.recordUpdatedLine();
		context.recordUpdatedLine();

		assertThat(context.getAttendance()).isNull();
		assertThat(context.isHeaderCreatedAutomatically()).isFalse();
		assertThat(context.getCreatedLineCount()).isZero();
		assertThat(context.getUpdatedLineCount()).isEqualTo(2);
		assertThat(factoryCalls).hasValue(0);
	}

	@Test
	void shouldCreateAutomaticHeaderOnlyOnceWhenFirstNewLineNeedsIt() {
		AtomicInteger factoryCalls = new AtomicInteger();
		MHR_Attendance attendance = mock(MHR_Attendance.class);
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(() -> {
			factoryCalls.incrementAndGet();
			return attendance;
		});

		MHR_Attendance firstResult = context.getOrCreateAttendance();
		MHR_Attendance secondResult = context.getOrCreateAttendance();
		context.recordCreatedLine();
		context.recordUpdatedLine();

		assertThat(firstResult).isSameAs(attendance);
		assertThat(secondResult).isSameAs(attendance);
		assertThat(context.isHeaderCreatedAutomatically()).isTrue();
		assertThat(context.getCreatedLineCount()).isOne();
		assertThat(context.getUpdatedLineCount()).isOne();
		assertThat(factoryCalls).hasValue(1);
	}

	@Test
	void shouldPreserveExistingHeaderForManualReimport() {
		MHR_Attendance attendance = mock(MHR_Attendance.class);
		AttendanceImportContext context = AttendanceImportContext.forExistingHeader(attendance);

		assertThat(context.getOrCreateAttendance()).isSameAs(attendance);
		assertThat(context.isHeaderCreatedAutomatically()).isFalse();
		assertThatThrownBy(context::discardAutomaticHeader)
				.isInstanceOf(IllegalStateException.class);
	}

	@Test
	void shouldDiscardOnlyAnUnusedAutomaticallyCreatedHeader() {
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(
				() -> mock(MHR_Attendance.class));
		context.getOrCreateAttendance();

		context.discardAutomaticHeader();

		assertThat(context.getAttendance()).isNull();
		assertThat(context.isHeaderCreatedAutomatically()).isFalse();
	}

	@Test
	void shouldRejectNullExistingHeader() {
		assertThatThrownBy(() -> AttendanceImportContext.forExistingHeader(null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void shouldRejectNullAutomaticHeaderFactory() {
		assertThatThrownBy(() -> AttendanceImportContext.forAutomaticImport(null))
				.isInstanceOf(NullPointerException.class);
	}

	@Test
	void shouldRejectNullHeaderReturnedByFactory() {
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(() -> null);

		assertThatThrownBy(context::getOrCreateAttendance)
				.isInstanceOf(NullPointerException.class)
				.hasMessageContaining("factory returned null");
		assertThat(context.isHeaderCreatedAutomatically()).isFalse();
	}

	@Test
	void shouldReportImportOutcomeInSummary() {
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(
				() -> mock(MHR_Attendance.class));
		context.getOrCreateAttendance();
		context.recordCreatedLine();
		context.recordCreatedLine();
		context.recordUpdatedLine();

		assertThat(context.getSummary())
				.contains("Líneas creadas: 2")
				.contains("líneas actualizadas: 1")
				.contains("cabecera creada: Sí");
	}

	@Test
	void shouldAllowAutomaticHeaderToBeCreatedAgainAfterCleanup() {
		AtomicInteger factoryCalls = new AtomicInteger();
		AttendanceImportContext context = AttendanceImportContext.forAutomaticImport(() -> {
			factoryCalls.incrementAndGet();
			return mock(MHR_Attendance.class);
		});
		context.getOrCreateAttendance();
		context.discardAutomaticHeader();

		MHR_Attendance recreated = context.getOrCreateAttendance();

		assertThat(recreated).isNotNull();
		assertThat(context.isHeaderCreatedAutomatically()).isTrue();
		assertThat(factoryCalls).hasValue(2);
	}
}
