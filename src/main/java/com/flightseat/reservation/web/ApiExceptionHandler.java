package com.flightseat.reservation.web;

import com.flightseat.reservation.ReservationException;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	@ExceptionHandler(ReservationException.class)
	ProblemDetail reservation(ReservationException exception) {
		return ProblemDetail.forStatusAndDetail(exception.getStatus(), exception.getMessage());
	}

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException exception,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		ProblemDetail detail = exception.getBody();
		detail.setProperty("errors", exception.getBindingResult().getFieldErrors().stream()
				.map(error -> Map.of("field", error.getField(), "message",
						Objects.requireNonNullElse(error.getDefaultMessage(), "invalid")))
				.toList());
		return handleExceptionInternal(exception, detail, headers, status, request);
	}

}
