package com.flightseat.reservation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.flightseat.reservation.booking.BookingRepository;
import com.flightseat.reservation.booking.BookingService;
import com.flightseat.reservation.booking.BookingStatus;
import com.flightseat.reservation.booking.HoldExpiryJob;
import com.flightseat.reservation.flight.FlightRepository;
import com.flightseat.reservation.flight.FlightService;
import com.flightseat.reservation.web.CreateBookingRequest;
import com.flightseat.reservation.web.CreateFlightRequest;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

@SpringBootTest
@AutoConfigureMockMvc
class ReservationApiTest {

	private static final LocalDate TRAVEL_DATE = LocalDate.of(2026, 6, 15);

	private static final Instant NOON = TRAVEL_DATE.atTime(12, 0).atZone(ZoneOffset.UTC).toInstant();

	private static final Instant EVENING = TRAVEL_DATE.atTime(18, 0).atZone(ZoneOffset.UTC).toInstant();

	private static final Duration BOOKING_CUTOFF = Duration.ofMinutes(45);

	private static final Duration HOLD_FOR = Duration.ofMinutes(15);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private BookingService bookingService;

	@Autowired
	private FlightService flightService;

	@Autowired
	private FlightRepository flightRepository;

	@Autowired
	private BookingRepository bookingRepository;

	@Autowired
	private HoldExpiryJob holdExpiryJob;

	@MockitoSpyBean
	private Clock clock;

	@BeforeEach
	void resetClock() {
		setClock(NOON);
		when(clock.getZone()).thenReturn(ZoneOffset.UTC);
	}

	@Test
	void closesBookingsFortyFiveMinutesBeforeDepartureInTheOriginZone() throws Exception {
		Instant dublinDeparture = localDeparture("Europe/Dublin");
		Instant newYorkDeparture = localDeparture("America/New_York");
		long dublin = createFlight("EI450", "DUB", "Europe/Dublin", dublinDeparture, 2);
		long newYork = createFlight("BA450", "JFK", "America/New_York", newYorkDeparture, 2);
		Instant dublinCutoff = dublinDeparture.minus(BOOKING_CUTOFF);

		setClock(dublinCutoff.minus(Duration.ofMinutes(1)));
		book(dublin, "ada@example.com").andExpect(status().isCreated());

		setClock(dublinCutoff);
		book(dublin, "late@example.com").andExpect(status().isConflict());
		book(newYork, "ny@example.com").andExpect(status().isCreated());
	}

	@Test
	void freesTheSeatWhenTheHoldIsCancelled() throws Exception {
		long flightId = createFlight("EI001", 1);
		long held = bookingId(book(flightId, "ada@example.com")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.seatNumber").value(1))
				.andExpect(jsonPath("$.status").value("HELD"))
				.andReturn());
		book(flightId, "bea@example.com").andExpect(status().isConflict());

		cancel(held).andExpect(status().isNoContent());

		book(flightId, "bea@example.com")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.seatNumber").value(1));
	}

	@Test
	void confirmsAHoldAfterTheCutoff() throws Exception {
		Instant departure = localDeparture("Europe/Dublin");
		long flightId = createFlight("EI046", "ORK", "Europe/Dublin", departure, 1);
		setClock(departure.minus(BOOKING_CUTOFF).minus(Duration.ofMinutes(5)));
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		setClock(departure.minus(BOOKING_CUTOFF).plus(Duration.ofMinutes(5)));
		confirm(bookingId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));
	}

	@Test
	void rejectsAnExpiredHoldAndReleasesTheSeat() throws Exception {
		long flightId = createFlight("EI015", 1);
		long heldId = bookingId(book(flightId, "bea@example.com").andExpect(status().isCreated()).andReturn());

		setClock(NOON.plus(HOLD_FOR));
		confirm(heldId).andExpect(status().isConflict());
		book(flightId, "cao@example.com")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.seatNumber").value(1));
	}

	@Test
	void scheduledJobExpiresDueHolds() throws Exception {
		long flightId = createFlight("EI060", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		setClock(NOON.plus(HOLD_FOR));
		holdExpiryJob.expireDueHolds();

		assertEquals(BookingStatus.EXPIRED, bookingStatus(bookingId));
	}

	@Test
	void twoConcurrentHoldsCannotTakeTheSameSeat() throws Exception {
		long flightId = createFlight("EI002", 1);

		long created = holdTogether(flightId);

		assertEquals(1, created);
		assertEquals(List.of(1), occupiedSeats(flightId));
	}

	@Test
	void listsFlightsForTheOriginLocalDate() throws Exception {
		createFlight("EI100", "DUB", "Europe/Dublin", localDeparture("Europe/Dublin"), 2);

		listFromDublin(TRAVEL_DATE)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.flightNumber == 'EI100')].seatsAvailable", contains(2)));
		listFromDublin(TRAVEL_DATE.plusDays(1))
				.andExpect(jsonPath("$[?(@.flightNumber == 'EI100')]", empty()));
	}

	@Test
	void deletesAFlightOnlyAfterItsBookingIsCancelled() throws Exception {
		long flightId = createFlight("EI101", 2);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		deleteFlight(flightId).andExpect(status().isConflict());
		cancel(bookingId).andExpect(status().isNoContent());
		deleteFlight(flightId).andExpect(status().isNoContent());
	}

	@Test
	void documentsProblemResponsesInTheOpenApiSpec() throws Exception {
		mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
				.andExpect(problemResponse("post", "/flights/{id}/bookings"))
				.andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.detail").exists())
				.andExpect(responseExists("post", "/bookings/{id}/confirm", "404"))
				.andExpect(responseExists("delete", "/admin/flights/{id}", "409"))
				.andExpect(jsonPath(response("post", "/flights/{id}/bookings", "201") + ".content['*/*'].schema.$ref")
						.value("#/components/schemas/BookingResponse"))
				.andExpect(responseExists("get", "/flights", "200"))
				.andExpect(problemResponse("get", "/flights"))
				.andExpect(responseExists("delete", "/bookings/{id}", "204"))
				.andExpect(flightsListOmits("404"))
				.andExpect(flightsListOmits("409"));
	}

	@Test
	void locationHeadersPointAtReadableResources() throws Exception {
		MvcResult created = postFlight("EI300", "DUB", "LHR", EVENING, "Europe/Dublin", 2)
				.andExpect(status().isCreated())
				.andReturn();
		long flightId = ((Number) JsonPath.read(created.getResponse().getContentAsString(), "$.id")).longValue();
		String flightLocation = location(created);
		mockMvc.perform(get(flightLocation))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.flightNumber").value("EI300"))
				.andExpect(jsonPath("$.seatsAvailable").value(2));

		String bookingLocation = location(book(flightId, "ada@example.com")
				.andExpect(status().isCreated())
				.andReturn());
		mockMvc.perform(get(bookingLocation))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("HELD"))
				.andExpect(jsonPath("$.passengerEmail").value("ada@example.com"));
		mockMvc.perform(get(flightLocation)).andExpect(jsonPath("$.seatsAvailable").value(1));

		mockMvc.perform(get("/flights/{id}", 999_999)).andExpect(status().isNotFound());
		mockMvc.perform(get("/bookings/{id}", 999_999)).andExpect(status().isNotFound());
	}

	@Test
	void rejectsAnIncompleteBooking() throws Exception {
		long flightId = createFlight("EI400", 1);

		postBooking(flightId, "", "not-an-email")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'passengerName')]").isNotEmpty());
	}

	@Test
	void rejectsABookingForAnUnknownFlight() throws Exception {
		postBooking(999_999, "Ada", "ada@example.com").andExpect(status().isNotFound());
	}

	@Test
	void rejectsADuplicateFlightNumberIgnoringCase() throws Exception {
		createFlight("EI500", 1);

		postFlight("ei500", "DUB", "LHR", EVENING, "Europe/Dublin", 1).andExpect(status().isConflict());
	}

	@Test
	void concurrentFlightCreationWithTheSameNumberYieldsOneFlight() throws Exception {
		CreateFlightRequest request = new CreateFlightRequest("EI501", "DUB", "Dublin", "LHR", "London", EVENING,
				"Europe/Dublin", 2);
		Action create = () -> flightService.create(request);

		// Any exception other than ReservationException (such as a raw constraint violation) fails the test.
		List<Boolean> outcomes = race(create, create, create, create);

		assertEquals(1, outcomes.stream().filter(created -> created).count());
		assertEquals(1, flightRepository.findAll().stream()
				.filter(flight -> flight.getFlightNumber().equals("EI501")).count());
	}

	@Test
	void rejectsInvalidFlights() throws Exception {
		postFlight("EI510", "DUB", "LHR", EVENING, "Mars/Olympus", 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Unknown time zone"));
		postFlight("EI510", "DUB", "LHR", EVENING, "+01:00", 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Unknown time zone"));
		postFlight("EI510", "D1B", "LHR", EVENING, "Europe/Dublin", 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'originAirport')]").isNotEmpty());
		postFlight("EI510", "DUB", "L R", EVENING, "Europe/Dublin", 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'destinationAirport')]").isNotEmpty());
		postFlight("EI510", "DUB", "LHR", NOON, "Europe/Dublin", 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.detail").value("Departure must be in the future"));
		postFlight("EI510", "DUB", "LHR", NOON.minus(Duration.ofHours(1)), "Europe/Dublin", 1)
				.andExpect(status().isBadRequest());
		postFlight("EI510", "DUB", "LHR", EVENING, "Europe/Dublin", 0)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'seatCapacity')]").isNotEmpty());
		postFlight("EI510", "DUB", "LHR", EVENING, "Europe/Dublin", CreateFlightRequest.MAX_SEATS + 1)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'seatCapacity')]").isNotEmpty());
		assertTrue(flightRepository.findAll().stream().noneMatch(flight -> flight.getFlightNumber().equals("EI510")));
	}

	@Test
	void rejectsOverlongPassengerFields() throws Exception {
		long flightId = createFlight("EI511", 1);

		postBooking(flightId, "x".repeat(101), "ada@example.com")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errors[?(@.field == 'passengerName')]").isNotEmpty());
	}

	@Test
	void rejectsCancellingTwiceAndConfirmingACancelledBooking() throws Exception {
		long flightId = createFlight("EI512", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		cancel(bookingId).andExpect(status().isNoContent());

		cancel(bookingId).andExpect(status().isConflict());
		confirm(bookingId).andExpect(status().isConflict());
		assertEquals(BookingStatus.CANCELLED, bookingStatus(bookingId));
	}

	@Test
	void refusesToCancelAConfirmedBookingOnceTheFlightHasDeparted() throws Exception {
		long flightId = createFlight("EI515", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());
		confirm(bookingId).andExpect(status().isOk());

		setClock(EVENING);

		cancel(bookingId)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.detail").value("The flight has already departed"));
		assertEquals(BookingStatus.CONFIRMED, bookingStatus(bookingId));
	}

	@Test
	void cancellingAnExpiredHoldIsRefusedBeforeAndAfterTheExpiryJob() throws Exception {
		long flightId = createFlight("EI513", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());
		setClock(NOON.plus(HOLD_FOR));

		cancel(bookingId).andExpect(status().isConflict());
		assertEquals(BookingStatus.HELD, bookingStatus(bookingId));

		holdExpiryJob.expireDueHolds();

		cancel(bookingId).andExpect(status().isConflict());
		assertEquals(BookingStatus.EXPIRED, bookingStatus(bookingId));
	}

	@Test
	void aConfirmedBookingHasNoHoldDeadline() throws Exception {
		long flightId = createFlight("EI514", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		MvcResult result = confirm(bookingId).andExpect(status().isOk()).andReturn();

		assertNull(JsonPath.<Object>read(result.getResponse().getContentAsString(), "$.holdExpiresAt"));
		assertNull(bookingRepository.findById(bookingId).orElseThrow().getHoldExpiresAt());
	}

	@Test
	void assignsTheLowestFreeSeatAndReusesGaps() throws Exception {
		long flightId = createFlight("EI520", 3);
		long first = bookingId(book(flightId, "a@example.com").andExpect(status().isCreated())
				.andExpect(jsonPath("$.seatNumber").value(1)).andReturn());
		long second = bookingId(book(flightId, "b@example.com").andExpect(status().isCreated())
				.andExpect(jsonPath("$.seatNumber").value(2)).andReturn());
		book(flightId, "c@example.com").andExpect(status().isCreated()).andExpect(jsonPath("$.seatNumber").value(3));
		book(flightId, "d@example.com").andExpect(status().isConflict());

		cancel(second).andExpect(status().isNoContent());

		book(flightId, "e@example.com").andExpect(status().isCreated()).andExpect(jsonPath("$.seatNumber").value(2));
		cancel(first).andExpect(status().isNoContent());
		book(flightId, "f@example.com").andExpect(status().isCreated()).andExpect(jsonPath("$.seatNumber").value(1));
	}

	@Test
	void filtersFlightsByOriginAndDestination() throws Exception {
		Instant departure = localDeparture("Europe/Dublin");
		createFlight("EI530", "QQA", "QQB", "Europe/Dublin", departure, 1);
		createFlight("EI531", "QQA", "QQC", "Europe/Dublin", departure, 1);
		createFlight("EI532", "QQD", "QQB", "Europe/Dublin", departure, 1);

		list("QQA", null, null).andExpect(jsonPath("$[*].flightNumber", containsInAnyOrder("EI530", "EI531")));
		list("qqa", "qqc", null).andExpect(jsonPath("$[*].flightNumber", contains("EI531")));
		list(null, "QQB", null).andExpect(jsonPath("$[*].flightNumber", containsInAnyOrder("EI530", "EI532")));
		list("QQA", "QQD", null).andExpect(jsonPath("$", empty()));
		list("QQA", null, TRAVEL_DATE).andExpect(jsonPath("$", hasSize(2)));
	}

	@Test
	void listsAvailabilityWithoutCountingCancelledOrExpiredHolds() throws Exception {
		Instant departure = localDeparture("Europe/Dublin");
		long flightId = createFlight("EI533", "QQE", "QQF", "Europe/Dublin", departure, 3);
		createFlight("EI534", "QQE", "QQF", "Europe/Dublin", departure, 2);
		long cancelled = bookingId(book(flightId, "a@example.com").andExpect(status().isCreated()).andReturn());
		long confirmed = bookingId(book(flightId, "b@example.com").andExpect(status().isCreated()).andReturn());
		confirm(confirmed).andExpect(status().isOk());
		cancel(cancelled).andExpect(status().isNoContent());
		book(flightId, "c@example.com").andExpect(status().isCreated());

		list("QQE", "QQF", null)
				.andExpect(jsonPath("$[?(@.flightNumber == 'EI533')].seatsAvailable", contains(1)))
				.andExpect(jsonPath("$[?(@.flightNumber == 'EI534')].seatsAvailable", contains(2)));

		setClock(NOON.plus(HOLD_FOR));

		list("QQE", "QQF", null)
				.andExpect(jsonPath("$[?(@.flightNumber == 'EI533')].seatsAvailable", contains(2)));
	}

	@Test
	void filtersByTheOriginLocalDateAcrossTheUtcMidnight() throws Exception {
		// 22:00 on 15 June in New York is already 16 June in UTC.
		Instant departure = TRAVEL_DATE.plusDays(1).atTime(2, 0).atZone(ZoneOffset.UTC).toInstant();
		createFlight("EI535", "QQG", "QQH", "America/New_York", departure, 1);

		list("QQG", null, TRAVEL_DATE).andExpect(jsonPath("$[*].flightNumber", contains("EI535")));
		list("QQG", null, TRAVEL_DATE.plusDays(1)).andExpect(jsonPath("$", empty()));
	}

	@Test
	void aFlightDeletedWhileBeingBookedLeavesNoOrphanBooking() throws Exception {
		long flightId = createFlight("EI540", 2);
		CreateBookingRequest passenger = new CreateBookingRequest("Passenger", "p@example.com");

		List<Boolean> outcomes = race(() -> bookingService.hold(flightId, passenger), () -> flightService.delete(flightId));

		boolean held = outcomes.get(0);
		boolean deleted = outcomes.get(1);
		assertTrue(held ^ deleted, "exactly one of hold and delete may win");
		assertEquals(held, flightRepository.existsById(flightId));
		assertEquals(held ? 1 : 0, bookingRepository.findAll().stream()
				.filter(booking -> booking.getFlight().getId().equals(flightId)).count());
	}

	@Test
	void confirmAndCancelRacingOnOneHoldAlwaysEndCancelled() throws Exception {
		long flightId = createFlight("EI541", 1);
		long bookingId = bookingId(book(flightId, "ada@example.com").andExpect(status().isCreated()).andReturn());

		List<Boolean> outcomes = race(() -> bookingService.confirm(bookingId), () -> bookingService.cancel(bookingId));

		assertTrue(outcomes.get(1), "cancel works on both a held and a confirmed booking");
		assertEquals(BookingStatus.CANCELLED, bookingStatus(bookingId));
		assertEquals(List.of(), occupiedSeats(flightId));
	}

	private void setClock(Instant instant) {
		when(clock.instant()).thenReturn(instant);
	}

	@FunctionalInterface
	private interface Action {

		void run() throws Exception;

	}

	/**
	 * Starts every action on its own thread behind a barrier and reports whether each one succeeded. A
	 * {@link ReservationException} counts as a refusal; any other exception fails the test.
	 */
	private static List<Boolean> race(Action... actions) throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(actions.length)) {
			CyclicBarrier barrier = new CyclicBarrier(actions.length);
			List<Future<Boolean>> futures = java.util.Arrays.stream(actions)
					.map(action -> executor.submit((Callable<Boolean>) () -> {
						barrier.await(5, TimeUnit.SECONDS);
						try {
							action.run();
							return true;
						}
						catch (ReservationException exception) {
							return false;
						}
					}))
					.toList();
			List<Boolean> outcomes = new java.util.ArrayList<>();
			for (Future<Boolean> future : futures) {
				outcomes.add(future.get(10, TimeUnit.SECONDS));
			}
			return outcomes;
		}
	}

	private ResultActions list(String origin, String destination, LocalDate date) throws Exception {
		var request = get("/flights");
		if (origin != null) {
			request = request.param("origin", origin);
		}
		if (destination != null) {
			request = request.param("destination", destination);
		}
		if (date != null) {
			request = request.param("date", date.toString());
		}
		return mockMvc.perform(request).andExpect(status().isOk());
	}

	private ResultActions postFlight(String number, String origin, String destination, Instant departure, String zone,
			int seats) throws Exception {
		return mockMvc.perform(post("/admin/flights")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"flightNumber":"%s","originAirport":"%s","originCity":"City","destinationAirport":"%s","destinationCity":"London","departure":"%s","originZone":"%s","seatCapacity":%d}
						""".formatted(number, origin, destination, departure, zone, seats)));
	}

	private ResultActions book(long flightId, String email) throws Exception {
		return postBooking(flightId, "Ada Lovelace", email);
	}

	private ResultActions postBooking(long flightId, String name, String email) throws Exception {
		return mockMvc.perform(post("/flights/{id}/bookings", flightId)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"passengerName":"%s","passengerEmail":"%s"}
						""".formatted(name, email)));
	}

	private ResultActions confirm(long bookingId) throws Exception {
		return mockMvc.perform(post("/bookings/{id}/confirm", bookingId));
	}

	private ResultActions cancel(long bookingId) throws Exception {
		return mockMvc.perform(delete("/bookings/{id}", bookingId));
	}

	private ResultActions deleteFlight(long flightId) throws Exception {
		return mockMvc.perform(delete("/admin/flights/{id}", flightId));
	}

	private ResultActions listFromDublin(LocalDate date) throws Exception {
		return mockMvc.perform(get("/flights").param("origin", "DUB").param("date", date.toString()));
	}

	private long createFlight(String number, int seats) throws Exception {
		return createFlight(number, "DUB", "Europe/Dublin", EVENING, seats);
	}

	private long createFlight(String number, String origin, String zone, Instant departure, int seats) throws Exception {
		return createFlight(number, origin, "LHR", zone, departure, seats);
	}

	private long createFlight(String number, String origin, String destination, String zone, Instant departure,
			int seats) throws Exception {
		MvcResult result = postFlight(number, origin, destination, departure, zone, seats)
				.andExpect(status().isCreated())
				.andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static long bookingId(MvcResult result) throws Exception {
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static String location(MvcResult result) {
		return Objects.requireNonNull(result.getResponse().getHeader("Location"), "missing Location header");
	}

	private BookingStatus bookingStatus(long bookingId) {
		return bookingRepository.findById(bookingId).orElseThrow().getStatus();
	}

	private List<Integer> occupiedSeats(long flightId) {
		return bookingRepository.findOccupiedSeatNumbers(flightId, BookingStatus.CONFIRMED, BookingStatus.HELD,
				clock.instant());
	}

	private static Instant localDeparture(String zone) {
		return TRAVEL_DATE.atTime(14, 30).atZone(ZoneId.of(zone)).toInstant();
	}

	private long holdTogether(long flightId) throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			CyclicBarrier barrier = new CyclicBarrier(2);
			List<Future<Boolean>> results = List.of(
					executor.submit(hold(barrier, flightId, "p0@example.com")),
					executor.submit(hold(barrier, flightId, "p1@example.com")));
			long created = 0;
			for (Future<Boolean> result : results) {
				if (result.get(10, TimeUnit.SECONDS)) {
					created++;
				}
			}
			return created;
		}
	}

	private Callable<Boolean> hold(CyclicBarrier barrier, long flightId, String email) {
		return () -> {
			barrier.await(5, TimeUnit.SECONDS);
			try {
				bookingService.hold(flightId, new CreateBookingRequest("Passenger", email));
				return true;
			}
			catch (ReservationException exception) {
				return false;
			}
		};
	}

	private static ResultMatcher problemResponse(String method, String path) {
		return jsonPath(response(method, path, "400") + ".content['application/problem+json'].schema.$ref")
				.value("#/components/schemas/ProblemDetail");
	}

	private static ResultMatcher responseExists(String method, String path, String status) {
		return jsonPath(response(method, path, status)).exists();
	}

	private static ResultMatcher flightsListOmits(String status) {
		return jsonPath(response("get", "/flights", status)).doesNotExist();
	}

	private static String response(String method, String path, String status) {
		return "$.paths['" + path + "']." + method + ".responses['" + status + "']";
	}

}
