package com.sgdts.sgdts.beneficiary.dto;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RegisterBeneficiaryRequest {

    @NotBlank(message = "Full name is required")
    @Size(max = 255)
    private String fullName;

    @Email(message = "Email must be valid")
    @NotBlank(message = "Email is required")
    @Size(max = 254)
    private String email;

    @NotBlank(message = "Aadhaar number is required")
    @Pattern(regexp = "^[0-9]{12}$", message = "Aadhaar number must contain exactly 12 digits")
    private String aadhaarNumber;

    @NotBlank(message = "Phone is required")
    @Pattern(regexp = "^[+0-9\\-\\s()]{7,20}$", message = "Phone must be valid")
    private String phone;

    @NotBlank(message = "Address is required")
    @Size(max = 1000)
    private String address;

    @NotBlank(message = "District is required")
    @Size(max = 255)
    private String district;

    @NotBlank(message = "State is required")
    @Size(max = 255)
    private String state;

    @NotNull(message = "Date of birth is required")
    @Past(message = "Date of birth must be in the past")
    private LocalDate dateOfBirth;
}
