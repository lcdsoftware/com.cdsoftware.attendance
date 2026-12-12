package com.cdsoftware.lirion.attendance.process;

import java.util.Objects;
import java.util.function.Supplier;

import com.cdsoftware.lirion.attendance.model.MHR_Attendance;

/**
 * Tracks the target header and result of one attendance file import.
 * Automatic imports create their header lazily, only when a new line needs it.
 */
final class AttendanceImportContext {

	private MHR_Attendance attendance;
	private final Supplier<MHR_Attendance> headerFactory;
	private boolean headerCreatedAutomatically;
	private int createdLineCount;
	private int updatedLineCount;

	static AttendanceImportContext forExistingHeader(MHR_Attendance attendance) {
		return new AttendanceImportContext(Objects.requireNonNull(attendance), null);
	}

	static AttendanceImportContext forAutomaticImport(Supplier<MHR_Attendance> headerFactory) {
		return new AttendanceImportContext(null, Objects.requireNonNull(headerFactory));
	}

	private AttendanceImportContext(MHR_Attendance attendance, Supplier<MHR_Attendance> headerFactory) {
		this.attendance = attendance;
		this.headerFactory = headerFactory;
	}

	MHR_Attendance getAttendance() {
		return attendance;
	}

	MHR_Attendance getOrCreateAttendance() {
		if (attendance == null) {
			attendance = Objects.requireNonNull(headerFactory.get(), "Attendance header factory returned null");
			headerCreatedAutomatically = true;
		}
		return attendance;
	}

	boolean isHeaderCreatedAutomatically() {
		return headerCreatedAutomatically;
	}

	void discardAutomaticHeader() {
		if (!headerCreatedAutomatically) {
			throw new IllegalStateException("An existing attendance header cannot be discarded");
		}
		attendance = null;
		headerCreatedAutomatically = false;
	}

	void recordCreatedLine() {
		createdLineCount++;
	}

	void recordUpdatedLine() {
		updatedLineCount++;
	}

	int getCreatedLineCount() {
		return createdLineCount;
	}

	int getUpdatedLineCount() {
		return updatedLineCount;
	}

	String getSummary() {
		return "Líneas creadas: " + createdLineCount
				+ ", líneas actualizadas: " + updatedLineCount
				+ ", cabecera creada: " + (headerCreatedAutomatically ? "Sí" : "No");
	}
}
