package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.PaymentDetailsRequest;
import com.apartmentledger.accounting.dto.PaymentDetailsResponse;
import com.apartmentledger.accounting.dto.ResidentPaymentDetailsResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.SocietyPaymentDetails;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.SocietyPaymentDetailsRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.operations.service.S3StorageService;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentDetailsServiceTest {

    @Mock private SocietyPaymentDetailsRepository detailsRepository;
    @Mock private BillRepository billRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private SocietyRepository societyRepository;
    @Mock private S3StorageService s3StorageService;
    @InjectMocks private PaymentDetailsService service;

    private final UUID societyId = UUID.randomUUID();
    private final UUID adminId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        when(detailsRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(s3StorageService.generateUploadPresignedUrl(anyString(), anyString())).thenReturn("https://s3/put");
        when(s3StorageService.generateDownloadPresignedUrl(anyString())).thenReturn("https://s3/get");
    }

    private PaymentDetailsResponse save(String vpa, String account, String ifsc, String qr) {
        return service.update(societyId, new PaymentDetailsRequest(vpa, "Green Park", "Green Park CHS", account, ifsc, "HDFC", qr), adminId);
    }

    @Test
    void savesAndNormalisesValidDetails() {
        PaymentDetailsResponse r = save(" green.park@okaxis ", "123456789012", "hdfc0001234", "");
        assertEquals("green.park@okaxis", r.upiVpa());
        assertEquals("HDFC0001234", r.ifsc());
        assertNull(r.upiQrS3Key());
        assertTrue(r.configured());
    }

    @Test
    void everythingIsOptionalButNothingMeansNotConfigured() {
        assertFalse(save("", null, null, null).configured());
        assertTrue(save("green@okaxis", null, null, null).configured());
        assertTrue(save(null, "123456", "HDFC0001234", null).configured());
    }

    private void saved(String vpa, String account, String ifsc) {
        SocietyPaymentDetails d = new SocietyPaymentDetails();
        d.setUpiVpa(vpa);
        d.setBankAccountNumber(account);
        d.setIfsc(ifsc);
        when(detailsRepository.findById(societyId)).thenReturn(Optional.of(d));
    }

    @Test
    void billsNeedAUpiIdOrACompleteBankAccount() {
        when(detailsRepository.findById(societyId)).thenReturn(Optional.empty());
        BadRequestException e = assertThrows(BadRequestException.class, () -> service.requireConfigured(societyId));
        assertEquals("PAYMENT_DETAILS_MISSING", e.getCode());
        assertEquals("Add your society's UPI ID or bank account in Settings > Payment details before generating bills",
                e.getMessage());

        saved(null, "123456789012", null);
        assertThrows(BadRequestException.class, () -> service.requireConfigured(societyId), "no IFSC");
        saved(null, null, "HDFC0001234");
        assertThrows(BadRequestException.class, () -> service.requireConfigured(societyId), "no account");

        saved("green@okaxis", null, null);
        service.requireConfigured(societyId);
        saved(null, "123456789012", "HDFC0001234");
        service.requireConfigured(societyId);
    }

    @Test
    void refusesInvalidValues() {
        for (String vpa : new String[] {"green", "g@ok", "green@ok1", "green park@okaxis", "green@"}) {
            assertThrows(BadRequestException.class, () -> save(vpa, null, null, null), vpa);
        }
        for (String account : new String[] {"12345", "1234567890123456789", "12345678A"}) {
            assertThrows(BadRequestException.class, () -> save(null, account, "HDFC0001234", null), account);
        }
        for (String ifsc : new String[] {"HDFC1001234", "HDF00012345", "HDFC000123"}) {
            assertThrows(BadRequestException.class, () -> save(null, "123456789", ifsc, null), ifsc);
        }
        assertThrows(BadRequestException.class, () -> save(null, "123456789", null, null), "account without IFSC");
        assertThrows(BadRequestException.class, () -> save(null, null, "HDFC0001234", null), "IFSC without account");
    }

    @Test
    void theQrKeyMustBeThisSocietysUpload() {
        String key = service.qrUploadUrl(societyId, "image/png", 1000).get("s3Key");
        assertEquals(key, save("green@okaxis", null, null, key).upiQrS3Key());
        String theirs = service.qrUploadUrl(UUID.randomUUID(), "image/png", 1000).get("s3Key");
        for (String bad : new String[] {theirs, "societies/" + societyId + "/documents/x.png", key + "/../../x.png"}) {
            assertThrows(BadRequestException.class, () -> save("green@okaxis", null, null, bad), bad);
        }
    }

    @Test
    void theQrImageIsPngOrJpegUpTo1Mb() {
        assertTrue(service.qrUploadUrl(societyId, "image/jpeg", 1024 * 1024).get("s3Key").endsWith(".jpg"));
        assertThrows(BadRequestException.class, () -> service.qrUploadUrl(societyId, "image/svg+xml", 10));
        assertThrows(BadRequestException.class, () -> service.qrUploadUrl(societyId, "image/png", 1024 * 1024 + 1));
        assertThrows(BadRequestException.class, () -> service.qrUploadUrl(societyId, "image/png", 0));
    }

    private Bill bill(UUID flatId) {
        Bill b = new Bill();
        b.setId(UUID.randomUUID());
        b.setSocietyId(societyId);
        b.setFlatId(flatId);
        b.setAptCode("ZAA001");
        b.setBillingMonth(LocalDate.of(2026, 5, 1));
        b.setTotalPaise(300_005L);
        b.setAmountPaidPaise(50_000L);
        b.setStatus("PARTIALLY_PAID");
        when(billRepository.findById(b.getId())).thenReturn(Optional.of(b));
        return b;
    }

    private void details(String vpa) {
        SocietyPaymentDetails d = new SocietyPaymentDetails();
        d.setUpiVpa(vpa);
        d.setPayeeName("Green Park & Co");
        d.setBankAccountNumber("123456789");
        d.setIfsc("HDFC0001234");
        when(detailsRepository.findById(societyId)).thenReturn(Optional.of(d));
    }

    @Test
    void theUpiLinkCarriesWhatIsLeftToPay() {
        UUID flatId = UUID.randomUUID();
        Bill b = bill(flatId);
        details("green@okaxis");
        when(paymentRepository.sumAmountByBillIdAndStatus(b.getId(), "SUBMITTED")).thenReturn(100_000L);

        ResidentPaymentDetailsResponse r = service.forResident(societyId, flatId, b.getId());

        assertEquals(150_005L, r.payablePaise());
        assertEquals("upi://pay?pa=green@okaxis&pn=Green%20Park%20%26%20Co&am=1500.05&cu=INR&tn=ZAA001%20May%202026", r.upiLink());
    }

    @Test
    void noLinkWithoutAUpiIdOrWithNothingLeftToPay() {
        UUID flatId = UUID.randomUUID();
        Bill b = bill(flatId);
        details(null);
        assertNull(service.forResident(societyId, flatId, b.getId()).upiLink());
        details("green@okaxis");
        assertNull(service.forResident(societyId, flatId, null).upiLink(), "no bill, no link");
        b.setStatus("VOID");
        assertEquals(0L, service.forResident(societyId, flatId, b.getId()).payablePaise());
        assertNull(service.forResident(societyId, flatId, b.getId()).upiLink());
    }

    @Test
    void anotherFlatsBillIsForbidden() {
        Bill b = bill(UUID.randomUUID());
        assertThrows(ForbiddenException.class, () -> service.forResident(societyId, UUID.randomUUID(), b.getId()));
    }
}
