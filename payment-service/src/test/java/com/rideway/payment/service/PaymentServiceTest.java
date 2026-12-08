package com.rideway.payment.service;

import com.rideway.payment.config.RazorpayProperties;
import com.rideway.payment.dto.CashCollectionRequest;
import com.rideway.payment.dto.CreateOrderRequest;
import com.rideway.payment.dto.PaymentOrderResponse;
import com.rideway.payment.dto.PaymentResponse;
import com.rideway.payment.dto.VerifyPaymentRequest;
import com.rideway.payment.entity.Payment;
import com.rideway.payment.enums.PaymentMethod;
import com.rideway.payment.enums.PaymentStatus;
import com.rideway.payment.repository.PaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private RazorpayProperties razorpayProperties;

    @InjectMocks
    private PaymentService paymentService;

    private UUID rideId;
    private UUID riderId;
    private UUID driverId;

    @BeforeEach
    void setUp() {
        rideId = UUID.randomUUID();
        riderId = UUID.randomUUID();
        driverId = UUID.randomUUID();
    }

    @Test
    void testSkipOrderWhenAlreadyPaid() {
        Payment existing = new Payment();
        existing.setRideId(rideId);
        existing.setRazorpayOrderId("order_Q7xP9L2mK1aB");
        existing.setAmount(new BigDecimal("120"));
        existing.setCurrency("INR");
        existing.setPaymentStatus(PaymentStatus.SUCCESS);

        CreateOrderRequest request = new CreateOrderRequest();
        request.setRideId(rideId);
        request.setRiderId(riderId);
        request.setAmount(new BigDecimal("120"));

        when(paymentRepository.findFirstByRideIdOrderByCreatedAtDesc(rideId)).thenReturn(Optional.of(existing));
        when(razorpayProperties.getKeyId()).thenReturn("rzp_test_RidewayKey");

        PaymentOrderResponse response = paymentService.createOnlineOrder(request);

        assertEquals("ALREADY_PAID", response.getStatus());
        assertEquals("order_Q7xP9L2mK1aB", response.getOrderId());
        verify(paymentRepository, never()).save(any());
    }

    @Test
    void testCreateOrderForNewRide() {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setRideId(rideId);
        request.setRiderId(riderId);
        request.setDriverId(driverId);
        request.setAmount(new BigDecimal("85"));

        when(paymentRepository.findFirstByRideIdOrderByCreatedAtDesc(rideId)).thenReturn(Optional.empty());
        when(razorpayProperties.getKeyId()).thenReturn("rzp_test_RidewayKey");

        PaymentOrderResponse response = paymentService.createOnlineOrder(request);

        assertEquals("ORDER_CREATED", response.getStatus());
        assertEquals(new BigDecimal("85"), response.getAmount());
        assertNotNull(response.getOrderId());
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void testVerifyOnlinePaymentSuccess() {
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setRideId(rideId);
        payment.setAmount(new BigDecimal("95"));
        payment.setCurrency("INR");
        payment.setPaymentMethod(PaymentMethod.ONLINE);
        payment.setPaymentStatus(PaymentStatus.ORDER_CREATED);
        payment.setRazorpayOrderId("order_rzp_mock_a1b2c3d4");

        VerifyPaymentRequest request = new VerifyPaymentRequest();
        request.setRideId(rideId);
        request.setRazorpayOrderId("order_rzp_mock_a1b2c3d4");
        request.setRazorpayPaymentId("pay_P9mK3xR7vN");
        request.setRazorpaySignature("sig_verified_2026");

        when(paymentRepository.findFirstByRideIdOrderByCreatedAtDesc(rideId)).thenReturn(Optional.of(payment));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.verifyPayment(request);

        assertEquals("SUCCESS", response.getPaymentStatus());
        assertEquals("pay_P9mK3xR7vN", response.getRazorpayPaymentId());
    }

    @Test
    void testVerifyMissingPaymentThrowsError() {
        VerifyPaymentRequest request = new VerifyPaymentRequest();
        request.setRideId(rideId);
        request.setRazorpayOrderId("order_missing");
        request.setRazorpayPaymentId("pay_missing");
        request.setRazorpaySignature("sig_invalid");

        when(paymentRepository.findFirstByRideIdOrderByCreatedAtDesc(rideId)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> paymentService.verifyPayment(request));
    }

    @Test
    void testCollectCashPayment() {
        CashCollectionRequest request = new CashCollectionRequest();
        request.setRideId(rideId);
        request.setDriverId(driverId);
        request.setRiderId(riderId);
        request.setAmountCollected(new BigDecimal("60"));

        when(paymentRepository.findFirstByRideIdOrderByCreatedAtDesc(rideId)).thenReturn(Optional.empty());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.collectCashPayment(request);

        assertEquals("CASH", response.getPaymentMethod());
        assertEquals("SUCCESS", response.getPaymentStatus());
        assertEquals(new BigDecimal("60"), response.getAmount());
    }

    @Test
    void testWebhookPaymentCaptured() {
        Payment payment = new Payment();
        payment.setRideId(rideId);
        payment.setAmount(new BigDecimal("110"));
        payment.setRazorpayOrderId("order_K8wT2bN5mQ");
        payment.setPaymentStatus(PaymentStatus.ORDER_CREATED);

        String payload = """
                {
                  "event": "payment.captured",
                  "payload": {
                    "payment": {
                      "entity": {
                        "id": "pay_N4xL8cM2pR",
                        "order_id": "order_K8wT2bN5mQ"
                      }
                    }
                  }
                }
                """;

        when(paymentRepository.findByRazorpayOrderId("order_K8wT2bN5mQ")).thenReturn(Optional.of(payment));

        paymentService.processWebhook(payload, null);

        assertEquals(PaymentStatus.SUCCESS, payment.getPaymentStatus());
        assertEquals("pay_N4xL8cM2pR", payment.getRazorpayPaymentId());
        verify(paymentRepository).save(payment);
    }
}
