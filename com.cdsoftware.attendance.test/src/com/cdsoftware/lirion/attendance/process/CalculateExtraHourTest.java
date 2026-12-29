package com.cdsoftware.lirion.attendance.process;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class CalculateExtraHourTest {

	private static final LocalDateTime NIGHT = at(18);

	@Test
	void shouldNotCountRestDayHoursTwiceAfterNightfall() {
		assertHours(CalculateExtraHour.split(at(13), at(20), NIGHT, true, 240), 4, 1, 0, 2, 0);
	}

	@Test
	void shouldLimitOrdinaryRestDayHoursToEight() {
		assertHours(CalculateExtraHour.split(at(8), at(12), NIGHT, true, 0), 4, 0, 0, 0, 0);
		assertHours(CalculateExtraHour.split(at(13), at(18), NIGHT, true, 240), 4, 1, 0, 0, 0);
		assertHours(CalculateExtraHour.split(at(14), at(22), NIGHT, true, 0), 8, 0, 0, 0, 0);
	}

	@Test
	void shouldSplitRestDayHoursAboveTheExtraHourLimit() {
		assertHours(CalculateExtraHour.split(at(13), at(22), NIGHT, true, 240), 4, 1, 0, 2, 2);
	}

	@Test
	void shouldKeepTheExtraHourLimitWhenEightHoursWereAlreadyWorked() {
		assertHours(CalculateExtraHour.split(at(15), at(18), NIGHT, true, 540), 0, 2, 1, 0, 0);
	}

	@Test
	void shouldKeepWorkingDaySplit() {
		assertHours(CalculateExtraHour.split(at(17), at(20), NIGHT, false, 0), 0, 1, 0, 2, 0);
		assertHours(CalculateExtraHour.split(at(17), at(22), NIGHT, false, 0), 0, 1, 0, 2, 2);
		assertHours(CalculateExtraHour.split(at(12), at(17), NIGHT, false, 0), 0, 3, 2, 0, 0);
	}

	@Test
	void shouldStartNightHoursWhenTheShiftEndsAfterNightfall() {
		assertHours(CalculateExtraHour.split(at(20), at(22), NIGHT, false, 0), 0, 0, 0, 2, 0);
	}

	private static LocalDateTime at(int hour) {
		return LocalDateTime.of(2026, 3, 7, hour, 0);
	}

	private static void assertHours(CalculateExtraHour.Hours hours, double ordinary, double day, double extendedDay, double night,
			double extendedNight) {
		assertThat(new double[] { hours.ordinary.doubleValue(), hours.day.doubleValue(), hours.extendedDay.doubleValue(),
				hours.night.doubleValue(), hours.extendedNight.doubleValue() })
				.containsExactly(ordinary, day, extendedDay, night, extendedNight);
	}
}
