package com.apartmentledger.support;

import static com.apartmentledger.config.rls.TestScopes.asSystem;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;

/** Seeds whole societies for integration tests. Writes run in system scope, as registration does. */
@TestComponent
public class ItFixtures {

    @Autowired private SocietyRepository societyRepository;
    @Autowired private AdminRepository adminRepository;
    @Autowired private FlatRepository flatRepository;
    @Autowired private ResidentRepository residentRepository;
    @Autowired private BillRepository billRepository;

    @Autowired private com.apartmentledger.accounting.repository.SocietyPaymentDetailsRepository paymentDetailsRepository;

    /** Where residents pay. Without it no bill can be created. */
    public void paymentDetails(UUID societyId, UUID adminId) {
        var d = new com.apartmentledger.accounting.entity.SocietyPaymentDetails();
        d.setSocietyId(societyId);
        d.setUpiVpa("society@okaxis");
        d.setUpdatedBy(adminId);
        d.setUpdatedAt(java.time.ZonedDateTime.now());
        asSystem(() -> paymentDetailsRepository.save(d));
    }

    /** A {@link #tenant()} that has not saved a UPI ID or bank account yet. */
    public Tenant tenantWithoutPaymentDetails() {
        Tenant t = tenant();
        asSystem(() -> {
            paymentDetailsRepository.deleteById(t.id());
            return null;
        });
        return t;
    }

    /** One society with payment details, an active admin and one occupied flat with an active resident. */
    public record Tenant(Society society, Admin admin, Flat flat, Resident resident) {
        public UUID id() {
            return society.getId();
        }
    }

    public Tenant tenant() {
        return asSystem(() -> {
            String prefix = nextPrefix();
            String tag = UUID.randomUUID().toString().substring(0, 8);
            Society society = societyRepository.save(Society.builder()
                    .name("IT Society " + tag)
                    .aptCodePrefix(prefix)
                    .lastAptCodeSeq(1L)
                    .lastTicketSeq(0)
                    .addressStreet("1 Test St")
                    .addressCity("Bengaluru")
                    .addressState("KA")
                    .addressPin("560001")
                    .lat(new BigDecimal("12.9716000"))
                    .lng(new BigDecimal("77.5946000"))
                    .locationAccuracyM(10)
                    .flatCountApprox(1)
                    .status("ACTIVE")
                    .build());
            Admin admin = adminRepository.save(Admin.builder()
                    .societyId(society.getId()).fullName("Admin " + tag).email("admin_" + tag + "@it.test")
                    .mobile(randomMobile()).passwordHash("hash").role("ADMIN").status("ACTIVE").build());
            paymentDetails(society.getId(), admin.getId());
            Flat flat = flatRepository.save(Flat.builder()
                    .societyId(society.getId()).flatNumber("101").block("A").floor(1).status("OCCUPIED").build());
            Resident resident = residentRepository.save(Resident.builder()
                    .societyId(society.getId()).flatId(flat.getId()).aptCode(prefix + "001")
                    .fullName("Resident " + tag).email("res_" + tag + "@it.test").mobile(randomMobile())
                    .ownershipType("OWNER").moveInDate(LocalDate.now())
                    .passwordHash("hash").status("ACTIVE").build());
            return new Tenant(society, admin, flat, resident);
        });
    }

    /** An unpaid maintenance bill for the tenant's flat. */
    public Bill bill(Tenant t, long totalPaise, LocalDate month) {
        Bill bill = new Bill();
        bill.setSocietyId(t.id());
        bill.setFlatId(t.flat().getId());
        bill.setAptCode(t.resident().getAptCode());
        bill.setBillingMonth(month);
        bill.setBaseAmountPaise(totalPaise);
        bill.setTotalPaise(totalPaise);
        bill.setDueDate(month.plusDays(9));
        bill.setCreatedBy(t.admin().getId());
        return asSystem(() -> billRepository.save(bill));
    }

    public Bill reload(Bill bill) {
        return asSystem(() -> billRepository.findById(bill.getId()).orElseThrow());
    }

    private static final java.util.concurrent.atomic.AtomicInteger PREFIX_SEQ = new java.util.concurrent.atomic.AtomicInteger();

    /** apt_code_prefix is unique. "Z" + two letters cannot clash with the hex prefixes older ITs use. */
    private static String nextPrefix() {
        int n = PREFIX_SEQ.getAndIncrement();
        return "Z" + (char) ('A' + (n / 26) % 26) + (char) ('A' + n % 26);
    }

    private static String randomMobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }
}
