package com.flightseat.reservation.flight;

import com.flightseat.reservation.config.ZoneIdConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.time.ZoneId;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Flight {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true)
	private String flightNumber;

	@Column(nullable = false, length = 3)
	private String originAirport;

	@Column(nullable = false)
	private String originCity;

	@Column(nullable = false, length = 3)
	private String destinationAirport;

	@Column(nullable = false)
	private String destinationCity;

	@Column(nullable = false)
	private Instant departure;

	@Column(nullable = false)
	@Convert(converter = ZoneIdConverter.class)
	private ZoneId originZone;

	@Min(1)
	@Column(nullable = false)
	private int seatCapacity;

}
