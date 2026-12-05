package com.flightseat.reservation.config;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.ZoneId;

@Converter
public class ZoneIdConverter implements AttributeConverter<ZoneId, String> {

	@Override
	public String convertToDatabaseColumn(ZoneId zoneId) {
		return zoneId == null ? null : zoneId.getId();
	}

	@Override
	public ZoneId convertToEntityAttribute(String zoneId) {
		return zoneId == null ? null : ZoneId.of(zoneId);
	}

}
