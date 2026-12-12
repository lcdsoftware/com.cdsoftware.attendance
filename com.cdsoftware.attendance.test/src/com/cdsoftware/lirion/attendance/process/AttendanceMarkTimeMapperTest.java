package com.cdsoftware.lirion.attendance.process;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.util.List;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class AttendanceMarkTimeMapperTest {

	@Test
	void shouldCompleteAnExistingLineAndKeepTheResultOnReplay() {
		var stored = new AttendanceMarkTimeMapper.AttendanceTimes(null, null, null, null);
		var incoming = AttendanceMarkTimeMapper.fromIndividualMarks(List.of(
				Timestamp.valueOf("1970-01-01 08:00:00"),
				Timestamp.valueOf("1970-01-01 17:00:00")));

		var merged = AttendanceMarkTimeMapper.merge(stored, incoming);
		var replay = AttendanceMarkTimeMapper.merge(merged, incoming);

		assertThat(replay.getTime1()).isEqualTo(incoming.getTime1());
		assertThat(replay.getTime2()).isNull();
		assertThat(replay.getTime3()).isNull();
		assertThat(replay.getTime4()).isEqualTo(incoming.getTime4());
	}

	@Test
	void shouldRejectNullMarkCollection() {
		assertThatThrownBy(() -> AttendanceMarkTimeMapper.fromIndividualMarks(null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("cannot be null");
	}

	@Test
	void shouldRejectEmptyMarkCollection() {
		assertThatThrownBy(() -> AttendanceMarkTimeMapper.fromIndividualMarks(Collections.emptyList()))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("No attendance marks");
	}

	@Test
	void shouldRejectNegativeBlackout() {
		assertThatThrownBy(() -> AttendanceMarkTimeMapper.fromIndividualMarks(
				Collections.singletonList(Timestamp.valueOf("2026-08-11 08:00:00")), -1L))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("cannot be negative");
	}

	@Test
	void shouldMapOneMarkOnlyAsEntry() {
		Timestamp entry = Timestamp.valueOf("2026-08-11 08:00:00");

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper
				.fromIndividualMarks(Collections.singletonList(entry));

		assertThat(result.getTime1()).isEqualTo(entry);
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isNull();
	}

	@Test
	void shouldIgnoreNullAndDuplicateMarks() {
		Timestamp entry = Timestamp.valueOf("2026-08-11 08:00:00");
		Timestamp exit = Timestamp.valueOf("2026-08-11 17:00:00");

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper
				.fromIndividualMarks(Arrays.asList(null, exit, entry, entry, null, exit));

		assertThat(result.getTime1()).isEqualTo(entry);
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(exit);
	}

	@Test
	void shouldMapTwoMarksToEntryAndExitEvenWhenUnordered() {
		Timestamp entry = Timestamp.valueOf("2026-07-28 08:00:00");
		Timestamp exit = Timestamp.valueOf("2026-07-28 17:00:00");

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper
				.fromIndividualMarks(Arrays.asList(exit, entry));

		assertThat(result.getTime1()).isEqualTo(entry);
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(exit);
	}

	@Test
	void shouldMapThreeMarksWithoutTreatingExitAsLunchReturn() {
		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(Arrays.asList(
				Timestamp.valueOf("2026-07-28 08:00:00"),
				Timestamp.valueOf("2026-07-28 12:00:00"),
				Timestamp.valueOf("2026-07-28 17:00:00")));

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-07-28 08:00:00"));
		assertThat(result.getTime2()).isEqualTo(Timestamp.valueOf("2026-07-28 12:00:00"));
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-07-28 17:00:00"));
	}

	@Test
	void shouldMapFourMarksToAllAttendanceSlots() {
		Timestamp entry = Timestamp.valueOf("2026-08-11 08:00:00");
		Timestamp breakStart = Timestamp.valueOf("2026-08-11 12:00:00");
		Timestamp breakEnd = Timestamp.valueOf("2026-08-11 13:00:00");
		Timestamp exit = Timestamp.valueOf("2026-08-11 17:00:00");

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(
				Arrays.asList(breakEnd, exit, entry, breakStart));

		assertThat(result.getTime1()).isEqualTo(entry);
		assertThat(result.getTime2()).isEqualTo(breakStart);
		assertThat(result.getTime3()).isEqualTo(breakEnd);
		assertThat(result.getTime4()).isEqualTo(exit);
	}

	@Test
	void shouldPreserveFirstAndLastMarksWhenMoreThanFourAreReported() {
		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(Arrays.asList(
				Timestamp.valueOf("2026-07-28 08:00:00"), Timestamp.valueOf("2026-07-28 09:00:00"),
				Timestamp.valueOf("2026-07-28 12:00:00"), Timestamp.valueOf("2026-07-28 13:00:00"),
				Timestamp.valueOf("2026-07-28 17:00:00")));

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-07-28 08:00:00"));
		assertThat(result.getTime2()).isEqualTo(Timestamp.valueOf("2026-07-28 09:00:00"));
		assertThat(result.getTime3()).isEqualTo(Timestamp.valueOf("2026-07-28 13:00:00"));
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-07-28 17:00:00"));
	}

	@Test
	void shouldRecalculateExistingIncorrectEntryWhenAnEarlierMarkArrives() {
		AttendanceMarkTimeMapper.AttendanceTimes stored = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-07-28 17:00:00"), null, null, null);
		AttendanceMarkTimeMapper.AttendanceTimes imported = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-07-28 12:00:00"), null, null, null);

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.merge(stored, imported);

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-07-28 12:00:00"));
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-07-28 17:00:00"));
	}

	@Test
	void shouldIgnoreConsecutiveMarksInsideConfiguredBlackout() {
		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(Arrays.asList(
				Timestamp.valueOf("2026-08-11 08:41:00"),
				Timestamp.valueOf("2026-08-11 08:41:27"),
				Timestamp.valueOf("2026-08-11 11:19:00"),
				Timestamp.valueOf("2026-08-11 11:19:15")),
				Duration.ofMinutes(10).toMillis());

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:41:00"));
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 11:19:00"));
	}

	@Test
	void shouldKeepMarkExactlyAtBlackoutBoundary() {
		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(Arrays.asList(
				Timestamp.valueOf("2026-08-11 08:00:00"),
				Timestamp.valueOf("2026-08-11 08:10:00")),
				Duration.ofMinutes(10).toMillis());

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:00:00"));
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 08:10:00"));
	}

	@Test
	void shouldMeasureBlackoutFromLastAcceptedMark() {
		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.fromIndividualMarks(Arrays.asList(
				Timestamp.valueOf("2026-08-11 08:00:00"),
				Timestamp.valueOf("2026-08-11 08:09:00"),
				Timestamp.valueOf("2026-08-11 08:18:00")),
				Duration.ofMinutes(10).toMillis());

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:00:00"));
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 08:18:00"));
	}

	@Test
	void shouldApplyBlackoutAgainWhenExistingTimesAreMerged() {
		AttendanceMarkTimeMapper.AttendanceTimes stored = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-08-11 08:41:00"),
				Timestamp.valueOf("2026-08-11 08:41:27"),
				Timestamp.valueOf("2026-08-11 11:19:00"),
				Timestamp.valueOf("2026-08-11 11:19:15"));

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.merge(
				stored, null, Duration.ofMinutes(10).toMillis());

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:41:00"));
		assertThat(result.getTime2()).isNull();
		assertThat(result.getTime3()).isNull();
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 11:19:00"));
	}

	@Test
	void shouldPreserveStoredBreakWhenNewEarlierEntryAndLaterExitArrive() {
		AttendanceMarkTimeMapper.AttendanceTimes stored = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-08-11 08:05:00"),
				Timestamp.valueOf("2026-08-11 12:00:00"),
				Timestamp.valueOf("2026-08-11 13:00:00"),
				Timestamp.valueOf("2026-08-11 16:55:00"));
		AttendanceMarkTimeMapper.AttendanceTimes imported = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-08-11 08:00:00"), null, null,
				Timestamp.valueOf("2026-08-11 17:00:00"));

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.merge(stored, imported);

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:00:00"));
		assertThat(result.getTime2()).isEqualTo(Timestamp.valueOf("2026-08-11 12:00:00"));
		assertThat(result.getTime3()).isEqualTo(Timestamp.valueOf("2026-08-11 13:00:00"));
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 17:00:00"));
	}

	@Test
	void shouldPreserveStoredBreakWhenOneLaterMarkExtendsExit() {
		AttendanceMarkTimeMapper.AttendanceTimes stored = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-08-11 08:00:00"),
				Timestamp.valueOf("2026-08-11 12:00:00"),
				Timestamp.valueOf("2026-08-11 13:00:00"),
				Timestamp.valueOf("2026-08-11 16:55:00"));
		AttendanceMarkTimeMapper.AttendanceTimes imported = new AttendanceMarkTimeMapper.AttendanceTimes(
				Timestamp.valueOf("2026-08-11 17:05:00"), null, null, null);

		AttendanceMarkTimeMapper.AttendanceTimes result = AttendanceMarkTimeMapper.merge(stored, imported);

		assertThat(result.getTime1()).isEqualTo(Timestamp.valueOf("2026-08-11 08:00:00"));
		assertThat(result.getTime2()).isEqualTo(Timestamp.valueOf("2026-08-11 12:00:00"));
		assertThat(result.getTime3()).isEqualTo(Timestamp.valueOf("2026-08-11 13:00:00"));
		assertThat(result.getTime4()).isEqualTo(Timestamp.valueOf("2026-08-11 17:05:00"));
	}

	@Test
	void shouldRejectMergeWhenNeitherSideContainsMarks() {
		assertThatThrownBy(() -> AttendanceMarkTimeMapper.merge(null, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("No attendance marks");
	}
}
