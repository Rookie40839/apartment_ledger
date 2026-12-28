package com.apartmentledger.config;

import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.operations.entity.Notice;
import com.apartmentledger.operations.repository.NoticeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Automatically seeds initial demo/test data for Admin and Resident login
 * if the database is currently empty.
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
public class DatabaseSeeder implements CommandLineRunner {

    private final SocietyRepository societyRepository;
    private final AdminRepository adminRepository;
    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final com.apartmentledger.operations.repository.ComplaintCategoryRepository complaintCategoryRepository;
    private final NoticeRepository noticeRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    @SystemScope
    public void run(String... args) {
        if (societyRepository.count() > 0) {
            log.info("Database already contains societies. Skipping demo data seeding.");
            return;
        }

        log.info("Empty database detected. Seeding test demo data for Admin and Resident...");

        // 1. Create Society
        Society society = Society.builder()
                .name("Green Valley Heights")
                .aptCodePrefix("GVH")
                .lastAptCodeSeq(2L)
                .lastTicketSeq(0)
                .addressStreet("100 MG Road, Koramangala")
                .addressCity("Bengaluru")
                .addressState("Karnataka")
                .addressPin("560001")
                .lat(new BigDecimal("12.9716000"))
                .lng(new BigDecimal("77.5946000"))
                .locationAccuracyM(10)
                .flatCountApprox(24)
                .status("ACTIVE")
                .build();
        society = societyRepository.save(society);

        // 2. Create Super Admin User
        Admin admin = Admin.builder()
                .societyId(society.getId())
                .fullName("Vikram Sharma")
                .email("admin@apartmentledger.com")
                .mobile("9876543210")
                .passwordHash(passwordEncoder.encode("Admin@123"))
                .role("SUPER_ADMIN")
                .status("ACTIVE")
                .build();
        adminRepository.save(admin);

        // 3. Create Sample Flats
        Flat flat101 = Flat.builder()
                .societyId(society.getId())
                .flatNumber("A-101")
                .block("A")
                .floor(1)
                .status("OCCUPIED")
                .build();
        flat101 = flatRepository.save(flat101);

        Flat flat102 = Flat.builder()
                .societyId(society.getId())
                .flatNumber("A-102")
                .block("A")
                .floor(1)
                .status("OCCUPIED")
                .build();
        flat102 = flatRepository.save(flat102);

        Flat flat201 = Flat.builder()
                .societyId(society.getId())
                .flatNumber("A-201")
                .block("A")
                .floor(2)
                .status("VACANT")
                .build();
        flatRepository.save(flat201);

        Flat flatB101 = Flat.builder()
                .societyId(society.getId())
                .flatNumber("B-101")
                .block("B")
                .floor(1)
                .status("VACANT")
                .build();
        flatRepository.save(flatB101);

        // 4. Create Residents
        Resident resident1 = Resident.builder()
                .societyId(society.getId())
                .flatId(flat101.getId())
                .aptCode("GVH000001")
                .fullName("Priya Patel")
                .email("resident@apartmentledger.com")
                .mobile("9876543211")
                .passwordHash(passwordEncoder.encode("Resident@123"))
                .ownershipType("OWNER")
                .moveInDate(LocalDate.of(2024, 1, 15))
                .status("ACTIVE")
                .regLat(new BigDecimal("12.9716000"))
                .regLng(new BigDecimal("77.5946000"))
                .regLocationAccuracyM(10)
                .regLocationMatch("GREEN")
                .build();
        residentRepository.save(resident1);

        Resident resident2 = Resident.builder()
                .societyId(society.getId())
                .flatId(flat102.getId())
                .aptCode("GVH000002")
                .fullName("Rahul Verma")
                .email("tenant@apartmentledger.com")
                .mobile("9876543212")
                .passwordHash(passwordEncoder.encode("Resident@123"))
                .ownershipType("TENANT")
                .moveInDate(LocalDate.of(2024, 6, 1))
                .status("ACTIVE")
                .regLat(new BigDecimal("12.9716000"))
                .regLng(new BigDecimal("77.5946000"))
                .regLocationAccuracyM(10)
                .regLocationMatch("GREEN")
                .build();
        residentRepository.save(resident2);

        // 5. Billing Configuration
        BillingConfig billingConfig = new BillingConfig();
        billingConfig.setSocietyId(society.getId());
        billingConfig.setDefaultMaintenancePaise(350000L); // Rs 3,500.00
        billingConfig.setDueDayOfMonth(10);
        billingConfig.setLateFeeType("FLAT");
        billingConfig.setLateFeeValuePaise(20000L); // Rs 200.00
        billingConfig.setLateFeeEffectiveFrom(LocalDate.of(2024, 1, 1));
        billingConfigRepository.save(billingConfig);

        // 6. Default Expense Categories
        ExpenseCategory catMaintenance = new ExpenseCategory();
        catMaintenance.setSocietyId(society.getId());
        catMaintenance.setName("Repairs & Maintenance");
        catMaintenance.setMonthlyBudgetPaise(5000000L); // Rs 50,000
        catMaintenance.setIsDefault(true);

        ExpenseCategory catSecurity = new ExpenseCategory();
        catSecurity.setSocietyId(society.getId());
        catSecurity.setName("Security Services");
        catSecurity.setMonthlyBudgetPaise(4000000L); // Rs 40,000
        catSecurity.setIsDefault(true);

        ExpenseCategory catUtilities = new ExpenseCategory();
        catUtilities.setSocietyId(society.getId());
        catUtilities.setName("Electricity & Water");
        catUtilities.setMonthlyBudgetPaise(3000000L); // Rs 30,000
        catUtilities.setIsDefault(true);

        ExpenseCategory catCleaning = new ExpenseCategory();
        catCleaning.setSocietyId(society.getId());
        catCleaning.setName("Housekeeping & Cleaning");
        catCleaning.setMonthlyBudgetPaise(2500000L); // Rs 25,000
        catCleaning.setIsDefault(true);

        expenseCategoryRepository.saveAll(List.of(catMaintenance, catSecurity, catUtilities, catCleaning));

        for (String name : com.apartmentledger.auth.service.RegistrationService.DEFAULT_COMPLAINT_CATEGORIES) {
            complaintCategoryRepository.save(com.apartmentledger.operations.entity.ComplaintCategory.builder()
                    .societyId(society.getId()).name(name).isDefault(true).build());
        }

        // 7. Welcome Notice
        Notice notice = Notice.builder()
                .societyId(society.getId())
                .title("Welcome to Green Valley Heights!")
                .body("Welcome to our community portal. You can view your maintenance bills, make payments, track expenses, raise complaints, and stay updated with community notices.")
                .postedBy(admin.getId())
                .isUrgent(false)
                .isArchived(false)
                .createdAt(OffsetDateTime.now())
                .build();
        noticeRepository.save(notice);

        log.info("=================================================================");
        log.info("Demo Seed Data Ready:");
        log.info("  Admin Login:    admin@apartmentledger.com  / Admin@123");
        log.info("  Resident Login: resident@apartmentledger.com / Resident@123");
        log.info("  Tenant Login:   tenant@apartmentledger.com   / Resident@123");
        log.info("=================================================================");
    }
}
