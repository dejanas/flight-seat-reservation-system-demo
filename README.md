# flight-seat-reservation-system-demo

Spring Boot API for holding, confirming, and cancelling flight seats. Java 21, JPA, and an in-memory H2 database. Data is dropped when the process stops.

## Run

Requires JDK 21.

```
.\mvnw.cmd spring-boot:run
```

On macOS or Linux, `./mvnw spring-boot:run`. The API listens on port 8080.

- Swagger UI: http://localhost:8080/swagger-ui.html
- H2 console: http://localhost:8080/h2-console — JDBC URL `jdbc:h2:mem:flightseat`, user `sa`, empty password

Startup seeds two flights when the database is empty: **FS100** Dublin (DUB) to London (LHR), and **FS200** New York (JFK) to Dublin (DUB).

### Tests

```
.\mvnw.cmd test
```

### Docker

The image builds the jar, then runs it on a Java 21 JRE. H2 stays in memory, so each container start is empty again.

```
docker build -t flight-seat-reservation .
docker run --rm -p 8080:8080 flight-seat-reservation
```

Stop the container with Ctrl+C.

## Booking rules

Bookings close 45 minutes before departure, in the origin airport's time zone. A new booking holds the lowest free seat for 15 minutes. The insert locks the flight row, so two requests cannot take the same seat. Confirming a hold does not apply the 45-minute cutoff again. Cancelling a held or confirmed booking frees the seat; a hold whose 15 minutes have passed can no longer be cancelled (409), whether or not the expiry job has run. Once the flight has departed, a confirmed booking can no longer be cancelled (409). A confirmed booking has no hold deadline (`holdExpiresAt` is `null`). Deleting a flight is refused while a held or confirmed booking remains.

`/admin` routes are not authenticated. Validation failures are 400, unknown ids are 404, and rule violations are 409. Errors use `application/problem+json`.

## Endpoints

- `GET /flights` lists flights that have not departed. Optional filters: `date` (origin-local departure date), `origin`, `destination` (airport codes).
- `GET /flights/{id}` returns one flight with its available seats, whether or not it has departed.
- `POST /flights/{id}/bookings` holds a seat. Body: `passengerName`, `passengerEmail`.
- `GET /bookings/{id}` returns one booking in any status.
- `POST /bookings/{id}/confirm` confirms a hold.
- `DELETE /bookings/{id}` cancels a held or confirmed booking.
- `POST /admin/flights` creates a flight.
- `DELETE /admin/flights/{id}` removes a flight with no active booking.

`departure` is a UTC instant. `originZone` is what turns that instant into local time. `departure` must be in the future, `originZone` must be a region id such as `Europe/Dublin`, and `seatCapacity` is 1 to 900. Airport codes are three letters, and flight numbers must be unique (a duplicate is a 409, including when two requests race). A Dublin departure of 14:30 in June, with bookings closing at 13:45 Dublin time:

```json
{
  "flightNumber": "FS300",
  "originAirport": "DUB",
  "originCity": "Dublin",
  "destinationAirport": "LHR",
  "destinationCity": "London",
  "departure": "2026-06-15T13:30:00Z",
  "originZone": "Europe/Dublin",
  "seatCapacity": 4
}
```

## Left out

Seat maps, passenger accounts, authentication, arrival times, and airport records. The flight list returns every upcoming flight in one response. A hold expires after 15 minutes, with no payment step between hold and confirm. The schema is created on startup (`ddl-auto=create-drop`) in PostgreSQL compatibility mode, so it can move to a persistent database later. Flight and Booking ids are `Long`; use a UUID only if a booking id becomes a public token.
