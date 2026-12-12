package com.cdsoftware.lirion.attendance.process;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Maps the chronological marks of one employee on one attendance day to the
 * four slots used by HR_AttendanceLine.
 */
public final class AttendanceMarkTimeMapper {

	private AttendanceMarkTimeMapper() {
	}

	public static AttendanceTimes fromIndividualMarks(List<Timestamp> marks) {
		return fromIndividualMarks(marks, 0L);
	}

	public static AttendanceTimes fromIndividualMarks(List<Timestamp> marks, long blackoutMillis) {
		if (blackoutMillis < 0) {
			throw new IllegalArgumentException("Attendance blackout cannot be negative");
		}
		if (marks == null) {
			throw new IllegalArgumentException("Attendance marks cannot be null");
		}

		LinkedHashSet<Timestamp> uniqueMarks = new LinkedHashSet<>();
		for (Timestamp mark : marks) {
			if (mark != null) {
				uniqueMarks.add(mark);
			}
		}

		List<Timestamp> validMarks = new ArrayList<>(uniqueMarks);
		validMarks.sort(Comparator.naturalOrder());
		validMarks = filterNearbyMarks(validMarks, blackoutMillis);
		if (validMarks.isEmpty()) {
			throw new IllegalArgumentException("No attendance marks were supplied");
		}
		Timestamp time1 = validMarks.get(0);
		if (validMarks.size() == 1) {
			return new AttendanceTimes(time1, null, null, null);
		}
		if (validMarks.size() == 2) {
			return new AttendanceTimes(time1, null, null, validMarks.get(1));
		}
		if (validMarks.size() == 3) {
			return new AttendanceTimes(time1, validMarks.get(1), null, validMarks.get(2));
		}
		// With extra marks, preserve the employee's first entry and last exit.
		// The closest marks to those boundaries are the best available values for
		// the optional break slots without discarding the work-day boundaries.
		return new AttendanceTimes(time1, validMarks.get(1),
				validMarks.get(validMarks.size() - 2), validMarks.get(validMarks.size() - 1));
	}

	/**
	 * Combines the marks already stored for an attendance day with marks from a
	 * new import. The result is recalculated chronologically, so a newly arrived
	 * earlier mark can become the entry and the old mark the exit.
	 */
	public static AttendanceTimes merge(AttendanceTimes storedTimes, AttendanceTimes importedTimes) {
		return merge(storedTimes, importedTimes, 0L);
	}

	public static AttendanceTimes merge(AttendanceTimes storedTimes, AttendanceTimes importedTimes,
			long blackoutMillis) {
		if (blackoutMillis < 0) {
			throw new IllegalArgumentException("Attendance blackout cannot be negative");
		}
		AttendanceTimes normalizedStoredTimes = normalize(storedTimes, blackoutMillis);
		AttendanceTimes normalizedImportedTimes = normalize(importedTimes, blackoutMillis);

		if (hasCompleteBreak(normalizedStoredTimes) && !hasBreak(normalizedImportedTimes)) {
			return preserveBreakAndExpandBoundaries(normalizedStoredTimes, normalizedImportedTimes);
		}
		if (hasCompleteBreak(normalizedImportedTimes) && !hasBreak(normalizedStoredTimes)) {
			return preserveBreakAndExpandBoundaries(normalizedImportedTimes, normalizedStoredTimes);
		}

		List<Timestamp> marks = new ArrayList<>();
		addTimes(marks, normalizedStoredTimes);
		addTimes(marks, normalizedImportedTimes);
		return fromIndividualMarks(marks, 0L);
	}

	private static AttendanceTimes normalize(AttendanceTimes times, long blackoutMillis) {
		if (times == null) {
			return null;
		}
		List<Timestamp> marks = new ArrayList<>();
		addTimes(marks, times);
		if (marks.stream().allMatch(Objects::isNull)) {
			return null;
		}
		return fromIndividualMarks(marks, blackoutMillis);
	}

	private static boolean hasCompleteBreak(AttendanceTimes times) {
		return times != null && times.getTime2() != null && times.getTime3() != null;
	}

	private static boolean hasBreak(AttendanceTimes times) {
		return times != null && (times.getTime2() != null || times.getTime3() != null);
	}

	private static AttendanceTimes preserveBreakAndExpandBoundaries(
			AttendanceTimes completeTimes, AttendanceTimes boundaryTimes) {
		Timestamp entry = completeTimes.getTime1();
		Timestamp exit = completeTimes.getTime4();
		if (boundaryTimes != null) {
			entry = earliest(entry, boundaryTimes.getTime1(), boundaryTimes.getTime4());
			exit = latest(exit, boundaryTimes.getTime1(), boundaryTimes.getTime4());
		}
		return new AttendanceTimes(entry, completeTimes.getTime2(), completeTimes.getTime3(), exit);
	}

	private static Timestamp earliest(Timestamp... values) {
		Timestamp result = null;
		for (Timestamp value : values) {
			if (value != null && (result == null || value.before(result))) {
				result = value;
			}
		}
		return result;
	}

	private static Timestamp latest(Timestamp... values) {
		Timestamp result = null;
		for (Timestamp value : values) {
			if (value != null && (result == null || value.after(result))) {
				result = value;
			}
		}
		return result;
	}

	private static List<Timestamp> filterNearbyMarks(List<Timestamp> sortedMarks, long blackoutMillis) {
		if (blackoutMillis == 0 || sortedMarks.size() < 2) {
			return sortedMarks;
		}

		List<Timestamp> filteredMarks = new ArrayList<>();
		Timestamp lastAccepted = null;
		for (Timestamp mark : sortedMarks) {
			if (lastAccepted == null || mark.getTime() - lastAccepted.getTime() >= blackoutMillis) {
				filteredMarks.add(mark);
				lastAccepted = mark;
			}
		}
		return filteredMarks;
	}

	private static void addTimes(List<Timestamp> marks, AttendanceTimes times) {
		if (times == null) {
			return;
		}
		marks.add(times.getTime1());
		marks.add(times.getTime2());
		marks.add(times.getTime3());
		marks.add(times.getTime4());
	}

	public static final class AttendanceTimes {
		private final Timestamp time1;
		private final Timestamp time2;
		private final Timestamp time3;
		private final Timestamp time4;

		public AttendanceTimes(Timestamp time1, Timestamp time2, Timestamp time3, Timestamp time4) {
			this.time1 = time1;
			this.time2 = time2;
			this.time3 = time3;
			this.time4 = time4;
		}

		public Timestamp getTime1() { return time1; }
		public Timestamp getTime2() { return time2; }
		public Timestamp getTime3() { return time3; }
		public Timestamp getTime4() { return time4; }
	}
}
