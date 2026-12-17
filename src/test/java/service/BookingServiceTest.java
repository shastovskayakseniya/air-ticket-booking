package service;

import config.ApplicationConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import model.Booking;
import model.Flight;
import model.Passenger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import repository.InMemorySeatRepository;
import repository.SeatRepository;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Тесты сервиса бронирования авиабилетов")
class BookingServiceTest {

    private BookingService service;
    private SeatRepository repository;
    private Flight flight;
    private Passenger ivan;
    private Passenger anna;

    @BeforeEach
    void setUp() {
        repository = new InMemorySeatRepository();

        ApplicationConfig config = ApplicationConfig.of("dev", 5, "strict");
        service = new BookingService(repository, new SimpleMeterRegistry(), config);

        flight = new Flight("SU-1234", "Moscow", "London", 10);
        ivan = new Passenger(1, "Ivan");
        anna = new Passenger(2, "Anna");
    }

    @Test
    @DisplayName("Успешное бронирование свободного места")
    void testSuccessfulBooking() {
        Booking booking = service.bookSeat(ivan, flight, 5);

        assertNotNull(booking);
        assertEquals(ivan, booking.getPassenger());
        assertEquals(flight, booking.getFlight());
        assertEquals(5, booking.getSeatNumber());
    }

    @Test
    @DisplayName("Нельзя забронировать уже занятое место")
    void testBookingAlreadyTakenSeat() {
        service.bookSeat(ivan, flight, 5);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> service.bookSeat(anna, flight, 5)
        );
        assertTrue(ex.getMessage().contains("already booked"));
    }

    @Test
    @DisplayName("Нельзя забронировать место с некорректным номером")
    void testBookingInvalidSeatNumber() {
        assertThrows(IllegalArgumentException.class,
                () -> service.bookSeat(ivan, flight, 0));
        assertThrows(IllegalArgumentException.class,
                () -> service.bookSeat(ivan, flight, 11));
    }

    @Test
    @DisplayName("Место 13 недоступно (бизнес-правило варианта 13)")
    void testSeat13IsForbidden() {
        Flight bigFlight = new Flight("SU-7777", "Minsk", "Paris", 20);
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> service.bookSeat(ivan, bigFlight, 13)
        );
        assertTrue(ex.getMessage().contains("13"));
    }

    @Test
    @DisplayName("Лимит активных бронирований из конфигурации (dev = 5)")
    void testMaxActiveOperationsLimit() {
        for (int i = 1; i <= 5; i++) {
            Passenger p = new Passenger(100 + i, "P" + i);
            service.bookSeat(p, flight, i);
        }
        assertEquals(5, repository.countBookedSeats(flight));

        Passenger extra = new Passenger(200, "Extra");
        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> service.bookSeat(extra, flight, 6)
        );
        assertTrue(ex.getMessage().contains("limit"));
    }

    @Test
    @DisplayName("Лимит из конфигурации test = 2 работает иначе, чем dev = 5")
    void testDifferentEnvDifferentLimit() {
        ApplicationConfig testConfig = ApplicationConfig.of("test", 2, "lenient");
        BookingService testService = new BookingService(
                new InMemorySeatRepository(), new SimpleMeterRegistry(), testConfig);

        Flight f = new Flight("SU-5555", "Minsk", "Warsaw", 10);
        testService.bookSeat(new Passenger(1, "A"), f, 1);
        testService.bookSeat(new Passenger(2, "B"), f, 2);

        IllegalStateException ex = assertThrows(
                IllegalStateException.class,
                () -> testService.bookSeat(new Passenger(3, "C"), f, 3)
        );
        assertTrue(ex.getMessage().contains("limit"));
    }

    @Test
    @DisplayName("Отмена освобождает место и не блокируется лимитом")
    void testCancelBooking() {
        service.bookSeat(ivan, flight, 5);
        assertEquals(1, repository.countBookedSeats(flight));

        service.cancelBooking(flight, 5);
        assertEquals(0, repository.countBookedSeats(flight));
    }

    @Test
    @DisplayName("Подсчёт свободных мест уменьшается после бронирования")
    void testAvailableSeatsCount() {
        assertEquals(10, service.getAvailableSeatsCount(flight));

        service.bookSeat(ivan, flight, 1);
        assertEquals(9, service.getAvailableSeatsCount(flight));

        service.bookSeat(anna, flight, 2);
        assertEquals(8, service.getAvailableSeatsCount(flight));
    }

    @Test
    void rejectsZeroPassengersPerBooking() {
        assertThrows(IllegalStateException.class, () ->
                ApplicationConfig.of("dev", 5, "strict", 0, 15, "s"));
    }

    @Test
    void rejectsInvalidHoldDuration() {
        assertThrows(IllegalStateException.class, () ->
                ApplicationConfig.of("dev", 5, "strict", 2, 0, "s"));
        assertThrows(IllegalStateException.class, () ->
                ApplicationConfig.of("dev", 5, "strict", 2, -5, "s"));
        assertThrows(IllegalStateException.class, () ->
                ApplicationConfig.of("dev", 5, "strict", 2, 2000, "s"));
    }

    /* @Test
    void demoFailureForLab8() {
        org.junit.jupiter.api.Assertions.fail("Demo: this test must block Deploy");}*/
    }




