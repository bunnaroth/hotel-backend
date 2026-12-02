package com.example.hotel.module.reservation.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.example.hotel.module.reservation.entity.Reservation;
import com.example.hotel.module.reservation.entity.ReservationLookupChallenge;
import com.example.hotel.module.reservation.entity.ReservationPayment;
import com.example.hotel.module.reservation.entity.RoomAllocation;
import com.example.hotel.module.reservation.enums.ReservationPaymentStatus;
import com.example.hotel.module.reservation.enums.ReservationStatus;
import com.example.hotel.module.reservation.repository.ReservationLookupChallengeRepository;
import com.example.hotel.module.reservation.repository.ReservationPaymentRepository;
import com.example.hotel.module.reservation.repository.ReservationRepository;
import com.example.hotel.module.reservation.repository.RoomAllocationRepository;
import com.example.hotel.module.room.entity.HotelRoom;
import com.example.hotel.module.room.entity.RoomType;
import com.example.hotel.module.room.enums.OperationalStatus;
import com.example.hotel.module.room.enums.RoomCategory;
import com.example.hotel.module.room.enums.RoomImageKey;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservationLookupServiceTest {

	@Test
	void verificationCodeCannotBeUsedWithAnotherEmailAddress() throws Exception {
		UUID challengeId = UUID.randomUUID();
		String code = "12345678";
		SecretKey signingKey = new SecretKeySpec(
				"reservation-lookup-test-key-0001".getBytes(StandardCharsets.UTF_8),
				"HmacSHA256");
		ReservationLookupChallenge challenge = new ReservationLookupChallenge(
				challengeId,
				null,
				hashLookup(signingKey, "pat@example.test"),
				"client-hash",
				hashCode(signingKey, challengeId, code),
				Instant.now().plusSeconds(600));
		ReservationLookupChallengeRepository challengeRepository =
				mock(ReservationLookupChallengeRepository.class);
		ReservationRepository reservationRepository = mock(ReservationRepository.class);
		when(challengeRepository.findByIdForUpdate(challengeId)).thenReturn(Optional.of(challenge));

		ReservationLookupService service = new ReservationLookupService(
				challengeRepository,
				reservationRepository,
				mock(ReservationPaymentRepository.class),
				mock(RoomAllocationRepository.class),
				mock(JavaMailSender.class),
				signingKey,
				"bookings@example.test",
				3,
				10);

		assertThrows(InvalidReservationLookupException.class,
				() -> service.verifyCode(challengeId, "other@example.test", code));
		verify(reservationRepository, never()).findAllForPublicLookupByEmail(any());
	}

	@Test
	void blankSenderAddressDoesNotAttemptToSendLookupEmail() {
		ReservationLookupChallengeRepository challengeRepository =
				mock(ReservationLookupChallengeRepository.class);
		ReservationRepository reservationRepository = mock(ReservationRepository.class);
		ReservationPaymentRepository paymentRepository = mock(ReservationPaymentRepository.class);
		RoomAllocationRepository roomAllocationRepository = mock(RoomAllocationRepository.class);
		JavaMailSender mailSender = mock(JavaMailSender.class);
		SecretKey signingKey = new SecretKeySpec(
				"reservation-lookup-test-key-0001".getBytes(StandardCharsets.UTF_8),
				"HmacSHA256");
		when(reservationRepository.existsByPrimaryGuest_EmailIgnoreCase("pat@example.test"))
				.thenReturn(true);

		ReservationLookupService service = new ReservationLookupService(
				challengeRepository,
				reservationRepository,
				paymentRepository,
				roomAllocationRepository,
				mailSender,
				signingKey,
				"",
				3,
				10);

		service.requestCode("pat@example.test", "127.0.0.1");

		verify(mailSender, never()).send(any(SimpleMailMessage.class));
	}

	@Test
	void verifiedLookupReturnsGroupedRoomCountsImagesAndLatestPaymentStatus() throws Exception {
		UUID challengeId = UUID.randomUUID();
		UUID reservationId = UUID.randomUUID();
		UUID secondReservationId = UUID.randomUUID();
		String code = "12345678";
		SecretKey signingKey = new SecretKeySpec(
				"reservation-lookup-test-key-0001".getBytes(StandardCharsets.UTF_8),
				"HmacSHA256");
		ReservationLookupChallenge challenge = new ReservationLookupChallenge(
				challengeId,
				null,
				hashLookup(signingKey, "pat@example.test"),
				"client-hash",
				hashCode(signingKey, challengeId, code),
				Instant.now().plusSeconds(600));
		Reservation reservation = mock(Reservation.class);
		when(reservation.getId()).thenReturn(reservationId);
		when(reservation.getBookingReference()).thenReturn("HTL-26-A8K92F");
		when(reservation.getCheckInDate()).thenReturn(LocalDate.of(2026, 12, 1));
		when(reservation.getCheckOutDate()).thenReturn(LocalDate.of(2026, 12, 4));
		when(reservation.getStatus()).thenReturn(ReservationStatus.CONFIRMED);
		Reservation secondReservation = mock(Reservation.class);
		when(secondReservation.getId()).thenReturn(secondReservationId);
		when(secondReservation.getBookingReference()).thenReturn("HTL-26-QW81ER");
		when(secondReservation.getCheckInDate()).thenReturn(LocalDate.of(2027, 1, 10));
		when(secondReservation.getCheckOutDate()).thenReturn(LocalDate.of(2027, 1, 12));
		when(secondReservation.getStatus()).thenReturn(ReservationStatus.PENDING);

		RoomType privateRoom = new RoomType(
				"STD", "Standard", RoomCategory.PRIVATE, RoomImageKey.PVT_SD,
				null, (short) 2, 10, BigDecimal.valueOf(100));
		RoomType dormitory = new RoomType(
				"DRM4", "Four-bed dormitory", RoomCategory.DORMITORY, RoomImageKey.DRM_4M,
				null, (short) 4, 10, BigDecimal.valueOf(25));
		List<RoomAllocation> allocations = List.of(
				new RoomAllocation(reservation, new HotelRoom("101", privateRoom, OperationalStatus.AVAILABLE), 1),
				new RoomAllocation(reservation, new HotelRoom("102", privateRoom, OperationalStatus.AVAILABLE), 1),
				new RoomAllocation(reservation, new HotelRoom("D1", dormitory, OperationalStatus.AVAILABLE), 3));
		ReservationPayment payment = mock(ReservationPayment.class);
		when(payment.getStatus()).thenReturn(ReservationPaymentStatus.CAPTURED);

		ReservationLookupChallengeRepository challengeRepository =
				mock(ReservationLookupChallengeRepository.class);
		ReservationRepository reservationRepository = mock(ReservationRepository.class);
		ReservationPaymentRepository paymentRepository = mock(ReservationPaymentRepository.class);
		RoomAllocationRepository roomAllocationRepository = mock(RoomAllocationRepository.class);
		when(challengeRepository.findByIdForUpdate(challengeId)).thenReturn(Optional.of(challenge));
		when(reservationRepository.findAllForPublicLookupByEmail("pat@example.test"))
				.thenReturn(List.of(reservation, secondReservation));
		when(roomAllocationRepository.findAllByReservation_Id(reservationId)).thenReturn(allocations);
		when(roomAllocationRepository.findAllByReservation_Id(secondReservationId)).thenReturn(List.of());
		when(paymentRepository.findFirstByReservation_IdOrderByCreatedAtDesc(reservationId))
				.thenReturn(Optional.of(payment));
		when(paymentRepository.findFirstByReservation_IdOrderByCreatedAtDesc(secondReservationId))
				.thenReturn(Optional.empty());

		ReservationLookupService service = new ReservationLookupService(
				challengeRepository,
				reservationRepository,
				paymentRepository,
				roomAllocationRepository,
				mock(JavaMailSender.class),
				signingKey,
				"bookings@example.test",
				3,
				10);

		var response = service.verifyCode(challengeId, "PAT@example.test", code);

		assertEquals(2, response.size());
		assertEquals("HTL-26-A8K92F", response.get(0).bookingReference());
		assertEquals("HTL-26-QW81ER", response.get(1).bookingReference());
		assertEquals(ReservationPaymentStatus.CAPTURED, response.get(0).paymentStatus());
		assertEquals(2, response.get(0).rooms().size());
		assertEquals("Four-bed dormitory", response.get(0).rooms().get(0).roomTypeName());
		assertEquals(RoomImageKey.DRM_4M, response.get(0).rooms().get(0).imageKey());
		assertEquals(3, response.get(0).rooms().get(0).quantity());
		assertEquals("Standard", response.get(0).rooms().get(1).roomTypeName());
		assertEquals(2, response.get(0).rooms().get(1).quantity());
	}

	private static String hashLookup(SecretKey signingKey, String email) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(signingKey);
		return HexFormat.of().formatHex(mac.doFinal(
				("lookup:" + email).getBytes(StandardCharsets.UTF_8)));
	}

	private static String hashCode(SecretKey signingKey, UUID challengeId, String code) throws Exception {
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(signingKey);
		return HexFormat.of().formatHex(mac.doFinal(
				("lookup-code:" + challengeId + ":" + code).getBytes(StandardCharsets.UTF_8)));
	}
}
