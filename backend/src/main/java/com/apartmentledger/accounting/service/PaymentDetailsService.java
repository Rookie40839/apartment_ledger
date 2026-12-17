package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.PaymentDetailsRequest;
import com.apartmentledger.accounting.dto.PaymentDetailsResponse;
import com.apartmentledger.accounting.dto.ResidentPaymentDetailsResponse;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.SocietyPaymentDetails;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.SocietyPaymentDetailsRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.S3StorageService;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** B2: the society's own UPI ID, bank account and QR image, which residents pay outside the app. */
@Service
@RequiredArgsConstructor
public class PaymentDetailsService {

    private static final Pattern UPI = Pattern.compile("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$");
    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern ACCOUNT = Pattern.compile("^[0-9]{6,18}$");
    private static final Pattern QR_FILE = Pattern.compile("[0-9a-f-]{36}\\.(png|jpg)");
    private static final Map<String, String> QR_TYPES = Map.of("image/png", "png", "image/jpeg", "jpg");
    static final long MAX_QR_BYTES = 1024 * 1024;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);

    private final SocietyPaymentDetailsRepository detailsRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final SocietyRepository societyRepository;
    private final S3StorageService s3StorageService;

    @Transactional(readOnly = true)
    public PaymentDetailsResponse get(UUID societyId) {
        return toResponse(find(societyId));
    }

    @Transactional(readOnly = true)
    public boolean canReceivePayments(UUID societyId) {
        return find(societyId).canReceivePayments();
    }

    /** Called before any bill is created: a bill nobody can pay only collects late fees. */
    @Transactional(readOnly = true)
    public void requireConfigured(UUID societyId) {
        if (!canReceivePayments(societyId)) {
            throw new BadRequestException("Add your society's UPI ID or bank account in Settings > Payment details "
                    + "before generating bills", BadRequestException.PAYMENT_DETAILS_MISSING);
        }
    }

    @Auditable(module = "SETTINGS", action = "UPDATE_PAYMENT_DETAILS")
    @Transactional
    public PaymentDetailsResponse update(UUID societyId, PaymentDetailsRequest r, UUID adminId) {
        String vpa = clean(r.upiVpa());
        if (vpa != null && !UPI.matcher(vpa).matches()) {
            throw new BadRequestException("Enter a valid UPI ID, for example society@okaxis");
        }
        String account = clean(r.bankAccountNumber());
        if (account != null && !ACCOUNT.matcher(account).matches()) {
            throw new BadRequestException("The account number must be 6 to 18 digits");
        }
        String ifsc = clean(r.ifsc());
        if (ifsc != null) {
            ifsc = ifsc.toUpperCase(Locale.ROOT);
            if (!IFSC.matcher(ifsc).matches()) {
                throw new BadRequestException("Enter a valid IFSC, for example HDFC0001234");
            }
        }
        // Residents cannot make a transfer with only one of the two.
        if ((account == null) != (ifsc == null)) {
            throw new BadRequestException("Enter both the account number and the IFSC, or neither");
        }
        String qr = clean(r.upiQrS3Key());
        if (qr != null && !(qr.startsWith(qrPrefix(societyId))
                && QR_FILE.matcher(qr.substring(qrPrefix(societyId).length())).matches())) {
            throw new BadRequestException("The QR image must come from the upload link");
        }

        SocietyPaymentDetails d = find(societyId);
        d.setSocietyId(societyId);
        d.setUpiVpa(vpa);
        d.setPayeeName(name(r.payeeName(), "The payee name"));
        d.setBankAccountName(name(r.bankAccountName(), "The account name"));
        d.setBankAccountNumber(account);
        d.setIfsc(ifsc);
        d.setBankName(name(r.bankName(), "The bank name"));
        d.setUpiQrS3Key(qr);
        d.setUpdatedBy(adminId);
        d.setUpdatedAt(ZonedDateTime.now());
        return toResponse(detailsRepository.save(d));
    }

    /** A signed upload link for the QR image (PNG or JPEG, up to 1 MB) and the key to save with the details. */
    public Map<String, String> qrUploadUrl(UUID societyId, String contentType, long sizeBytes) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        String ext = QR_TYPES.get(type);
        if (ext == null) throw new BadRequestException("The QR image must be PNG or JPEG");
        if (sizeBytes <= 0 || sizeBytes > MAX_QR_BYTES) {
            throw new BadRequestException("The QR image must be between 1 byte and 1 MB");
        }
        String key = qrPrefix(societyId) + UUID.randomUUID() + "." + ext;
        return Map.of("url", s3StorageService.generateUploadPresignedUrl(key, type), "s3Key", key);
    }

    /** For a resident of {@code flatId}; {@code billId} is optional and must be that flat's bill. */
    @Transactional(readOnly = true)
    public ResidentPaymentDetailsResponse forResident(UUID societyId, UUID flatId, UUID billId) {
        SocietyPaymentDetails d = find(societyId);
        Long payable = null;
        String link = null;
        if (billId != null) {
            Bill bill = billRepository.findById(billId)
                    .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
            if (!bill.getSocietyId().equals(societyId) || !bill.getFlatId().equals(flatId)) {
                throw new ForbiddenException("Bill does not belong to your flat");
            }
            payable = SubmittedPaymentService.isPayable(bill)
                    ? Math.max(0L, bill.getTotalPaise() - bill.getAmountPaidPaise()
                        - paymentRepository.sumAmountByBillIdAndStatus(billId, SubmittedPaymentService.SUBMITTED))
                    : 0L;
            if (d.getUpiVpa() != null && payable > 0) {
                link = upiLink(d, societyId, payable, bill);
            }
        }
        return new ResidentPaymentDetailsResponse(d.canReceivePayments(), d.getUpiVpa(), d.getPayeeName(),
                d.getBankAccountName(), d.getBankAccountNumber(), d.getIfsc(), d.getBankName(), qrUrl(d), payable, link);
    }

    private SocietyPaymentDetails find(UUID societyId) {
        return detailsRepository.findById(societyId).orElseGet(SocietyPaymentDetails::new);
    }

    private String upiLink(SocietyPaymentDetails d, UUID societyId, long paise, Bill bill) {
        String payee = d.getPayeeName() != null ? d.getPayeeName()
                : societyRepository.findById(societyId).map(Society::getName).orElse("Society");
        return "upi://pay?pa=" + d.getUpiVpa()
                + "&pn=" + encode(payee)
                + "&am=" + SubmittedPaymentService.rupees(paise)
                + "&cu=INR&tn=" + encode(bill.getAptCode() + " " + MONTH.format(bill.getBillingMonth()));
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private PaymentDetailsResponse toResponse(SocietyPaymentDetails d) {
        return new PaymentDetailsResponse(d.canReceivePayments(), d.getUpiVpa(), d.getPayeeName(), d.getBankAccountName(),
                d.getBankAccountNumber(), d.getIfsc(), d.getBankName(), d.getUpiQrS3Key(), qrUrl(d), d.getUpdatedAt());
    }

    private String qrUrl(SocietyPaymentDetails d) {
        return d.getUpiQrS3Key() == null ? null : s3StorageService.generateDownloadPresignedUrl(d.getUpiQrS3Key());
    }

    private static String qrPrefix(UUID societyId) {
        return "societies/" + societyId + "/payment-qr/";
    }

    private static String name(String value, String what) {
        String s = clean(value);
        if (s != null && s.length() > 100) throw new BadRequestException(what + " must be at most 100 characters");
        return s;
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
