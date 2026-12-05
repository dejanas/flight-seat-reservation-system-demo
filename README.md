# flight-seat-reservation-system-demo

Simplified backend application for flight seat reservation system.

## Simplifications and extensions

The demo leaves out parts of a production reservation system on purpose. Each note says what was simplified and how the same idea could be extended.

### Seats

A flight stores only `seatCapacity`. A booking stores a `seatNumber`. There is no seat map, cabin, row, or seat entity.

A fuller model would give each seat its own record (cabin, row, position) and treat availability as a property of that seat.

### Passengers

A booking stores `passengerName` and `passengerEmail` directly. There is no passenger or account entity, and no authentication.

Those fields could move onto a passenger (or user) that a booking references, with login and a history of that person's bookings.

### Schedule and airports

A flight has one `departure` instant, the origin `ZoneId`, airport codes, and city names as strings. There is no arrival time, duration, destination time zone, or airport entity.

The schedule could add arrival and block time, and airport codes could point at an airport record that owns the city and time zone.

### Holds

`BookingStatus` includes `HELD` and `EXPIRED`, and a booking can store `holdExpiresAt`. Nothing yet releases a hold when that instant passes.

A scheduled job (or a check at read and write time) could expire holds and free the seat. Payment and ticketing could sit between `HELD` and `CONFIRMED`.

### Database

The app uses an in-memory H2 database with `ddl-auto=create-drop`. Data disappears when the process stops. The JDBC URL already runs H2 in PostgreSQL compatibility mode. Two flights are seeded on startup when the database is empty.

The same schema can run against a persistent PostgreSQL database, with migrations instead of `create-drop`, and with flights loaded from an external source instead of `FlightSeeder`.

### Identifiers

`Flight` and `Booking` use `GenerationType.IDENTITY`. That matches an H2 demo: a simple schema, ids that are never shown as a security boundary, and no insert batching to protect.

If this moves to PostgreSQL and bookings are inserted in bursts, switch those two ids to `SEQUENCE` with an `allocationSize` that matches the sequence increment. Keep `Long`. Add a UUID only if a booking id becomes a public token.
