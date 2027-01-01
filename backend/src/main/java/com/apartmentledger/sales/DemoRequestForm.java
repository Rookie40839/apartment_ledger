package com.apartmentledger.sales;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** What the website's demo form sends. */
public record DemoRequestForm(
        @NotBlank(message = "Enter your name.") @Size(max = 100) String name,
        @NotBlank(message = "Enter a mobile number.")
        @Pattern(regexp = "^(\\+91|0)?[6-9]\\d{9}$", message = "Enter a 10-digit mobile number.") String mobile,
        @NotBlank(message = "Enter your society's name.") @Size(max = 150) String societyName,
        @NotBlank(message = "Enter your city.") @Size(max = 80) String city,
        @NotNull(message = "Enter the number of flats.")
        @Min(value = 1, message = "Enter the number of flats.")
        @Max(value = 20000, message = "Enter the number of flats.") Integer flatCount) {
}
