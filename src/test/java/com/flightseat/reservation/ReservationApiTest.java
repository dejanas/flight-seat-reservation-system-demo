package com.flightseat.reservation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import com.flightseat.reservation.web.CreateBookingRequest;
import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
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

	private void setClock(Instant instant) {
		when(clock.instant()).thenReturn(instant);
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
		MvcResult result = mockMvc.perform(post("/admin/flights")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"flightNumber":"%s","originAirport":"%s","originCity":"City","destinationAirport":"LHR","destinationCity":"London","departure":"%s","originZone":"%s","seatCapacity":%d}
						""".formatted(number, origin, departure, zone, seats)))
				.andExpect(status().isCreated())
				.andReturn();
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static long bookingId(MvcResult result) throws Exception {
		return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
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
