package service;

import config.ApplicationConfig;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import model.Booking;
import model.Flight;
import model.Passenger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import repository.SeatRepository;
import java.util.List;
import model.Booking;
import java.util.ArrayList;
import java.util.List;

public class BookingService {
    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final SeatRepository seatRepository;
    private final ApplicationConfig config;

    private final Counter totalOps;
    private final Counter successOps;
    private final Counter errorOps;
    private final Counter bookingCreated;
    private final Counter bookingCancelled;

    public BookingService(SeatRepository seatRepository,
                          MeterRegistry registry,
                          ApplicationConfig config) {
        this.seatRepository = seatRepository;
        this.config = config;

        this.totalOps = registry.counter("application_operations_total");
        this.successOps = registry.counter("application_operations_success_total");
        this.errorOps = registry.counter("application_operations_error_total");
        this.bookingCreated = registry.counter("booking_created_total");
        this.bookingCancelled = registry.counter("booking_cancelled_total");

        log.info("Config loaded: environment={}, max.active.operations={}, availability.check.mode={}",
                config.getEnvironment(),
                config.getMaxActiveOperations(),
                config.getAvailabilityCheckMode());
        log.info("Individual config: max.passengers.per.booking={}, hold.duration.minutes={}",
                config.getMaxPassengersPerBooking(),
                config.getHoldDurationMinutes());
    }

    public Booking bookSeat(Passenger passenger, Flight flight, int seatNumber) {
        log.info("Booking request: passenger={}, flight={}, seat={}",
                passenger.getName(), flight.getFlightNumber(), seatNumber);

        int currentActive = seatRepository.countBookedSeats(flight);
        if (currentActive >= config.getMaxActiveOperations()) {
            errorOps.increment();
            log.error("Active bookings limit reached: {} (environment: {})",
                    config.getMaxActiveOperations(), config.getEnvironment());
            throw new IllegalStateException(
                    "Active bookings limit reached: " + config.getMaxActiveOperations()
                            + " (environment: " + config.getEnvironment() + ")");
        }

        if (seatNumber < 1 || seatNumber > flight.getTotalSeats()) {
            errorOps.increment();
            log.error("Booking error: invalid seat number {}", seatNumber);
            throw new IllegalArgumentException("Invalid seat number: " + seatNumber);
        }

        if (seatNumber == 13) {
            errorOps.increment();
            log.error("Booking error: seat 13 is not available");
            throw new IllegalArgumentException("Seat 13 is not available for booking");
        }

        if (!seatRepository.isSeatAvailable(flight, seatNumber)) {
            errorOps.increment();
            log.warn("Seat {} is already taken on flight {}",
                    seatNumber, flight.getFlightNumber());
            throw new IllegalStateException("Seat " + seatNumber +
                    " is already booked on flight " + flight.getFlightNumber());
        }

        Booking booking = new Booking(passenger, flight, seatNumber);
        seatRepository.bookSeat(flight, booking);

        totalOps.increment();
        successOps.increment();
        bookingCreated.increment();
        log.info("Booking created (active on flight: {}/{})",
                seatRepository.countBookedSeats(flight), config.getMaxActiveOperations());
        return booking;
    }

    /**
     * Групповое бронирование: несколько пассажиров в одном бронировании.
     * Индивидуальное задание: лимит max.passengers.per.booking.
     */
    public List<Booking> bookGroup(Flight flight,
                                   List<Passenger> passengers,
                                   List<Integer> seatNumbers) {
        if (passengers == null || passengers.isEmpty()) {
            throw new IllegalArgumentException("Passengers list must not be empty");
        }
        if (seatNumbers == null || seatNumbers.size() != passengers.size()) {
            throw new IllegalArgumentException("Passengers and seats count mismatch");
        }

        if (passengers.size() > config.getMaxPassengersPerBooking()) {
            errorOps.increment();
            log.error("Max passengers per booking exceeded: requested={}, max={} (environment: {})",
                    passengers.size(),
                    config.getMaxPassengersPerBooking(),
                    config.getEnvironment());
            throw new IllegalArgumentException(
                    "Max passengers per booking exceeded: "
                            + config.getMaxPassengersPerBooking()
                            + " (requested: " + passengers.size() + ")");
        }

        List<Booking> result = new ArrayList<>();
        for (int i = 0; i < passengers.size(); i++) {
            result.add(bookSeat(passengers.get(i), flight, seatNumbers.get(i)));
        }

        log.info("Group booking created: {} passengers on flight {}, hold: {} min",
                result.size(), flight.getFlightNumber(), config.getHoldDurationMinutes());
        return result;
    }

    public void cancelBooking(Flight flight, int seatNumber) {
        totalOps.increment();

        log.info("Cancel request: flight={}, seat={}", flight.getFlightNumber(), seatNumber);
        if (seatRepository.isSeatAvailable(flight, seatNumber)) {
            errorOps.increment();
            log.warn("Attempt to cancel non-existent booking: flight={}, seat={}",
                    flight.getFlightNumber(), seatNumber);
            throw new IllegalStateException("Booking not found");
        }

        seatRepository.cancelBooking(flight, seatNumber);

        successOps.increment();
        bookingCancelled.increment();
        log.info("Booking cancelled (active on flight: {}/{})",
                seatRepository.countBookedSeats(flight), config.getMaxActiveOperations());
    }

    /**
     * Административная отмена по секрету (индивидуальное задание).
     * Секрет берётся из переменной окружения APP_SECRET / TEST_SECRET.
     */
    public void adminCancelBooking(Flight flight, int seatNumber, String secret) {
        log.info("Admin cancel request: flight={}, seat={}", flight.getFlightNumber(), seatNumber);

        if (secret == null || secret.isBlank()) {
            errorOps.increment();
            log.error("Admin cancel rejected: secret not provided");
            throw new SecurityException("Admin secret required");
        }

        String expected = config.getAdminSecret();
        if (expected == null || expected.isBlank()) {
            errorOps.increment();
            log.error("Admin cancel rejected: admin secret not configured");
            throw new SecurityException("Admin secret not configured");
        }

        if (!secret.equals(expected)) {
            errorOps.increment();
            log.error("Admin cancel rejected: invalid admin secret");
            throw new SecurityException("Invalid admin secret");
        }

        log.info("Admin cancel authorized for flight={}, seat={}",
                flight.getFlightNumber(), seatNumber);
        cancelBooking(flight, seatNumber);
    }

    public int getAvailableSeatsCount(Flight flight) {
        return flight.getTotalSeats() - seatRepository.countBookedSeats(flight);
    }

    public int getMaxActiveOperations() {
        return config.getMaxActiveOperations();
    }

    public int getMaxPassengersPerBooking() {
        return config.getMaxPassengersPerBooking();
    }

    public int getHoldDurationMinutes() {
        return config.getHoldDurationMinutes();
    }

    public String getEnvironment() {
        return config.getEnvironment();
    }
}