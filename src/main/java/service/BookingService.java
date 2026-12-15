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

public class BookingService {
    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final SeatRepository seatRepository;
    private final ApplicationConfig config;

    // --- МЕТРИКИ ---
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
    }

    public Booking bookSeat(Passenger passenger, Flight flight, int seatNumber) {
        log.info("Booking request: passenger={}, flight={}, seat={}",
                passenger.getName(), flight.getFlightNumber(), seatNumber);

        // --- Проверка лимита активных бронирований (из внешней конфигурации) ---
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

        // НОВОЕ БИЗНЕС-ПРАВИЛО (Вариант 13)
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

    public int getAvailableSeatsCount(Flight flight) {
        return flight.getTotalSeats() - seatRepository.countBookedSeats(flight);
    }

    public int getMaxActiveOperations() {
        return config.getMaxActiveOperations();
    }

    public String getEnvironment() {
        return config.getEnvironment();
    }
}