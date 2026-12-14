package com.example.core.util

sealed interface ValidationResult {
  data object Valid : ValidationResult

  data class Invalid(val message: String) : ValidationResult
}

object FormValidators {
  private val EMAIL_REGEX =
    Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

  fun validateEmail(email: String): ValidationResult {
    val trimmed = email.trim()
    return when {
      trimmed.isEmpty() -> ValidationResult.Invalid("Email address is required.")
      !EMAIL_REGEX.matches(trimmed) ->
        ValidationResult.Invalid("Enter a valid email address.")
      else -> ValidationResult.Valid
    }
  }

  fun validateUsername(username: String): ValidationResult {
    val trimmed = username.trim()
    return when {
      trimmed.length < 3 ->
        ValidationResult.Invalid("Username must be at least 3 characters.")
      trimmed.length > 24 ->
        ValidationResult.Invalid("Username must be 24 characters or fewer.")
      !trimmed.all { it.isLetterOrDigit() || it == '_' || it == '-' } ->
        ValidationResult.Invalid("Use only letters, numbers, underscores, or hyphens.")
      else -> ValidationResult.Valid
    }
  }

  fun validateLoginPassword(password: String): ValidationResult {
    return if (password.isEmpty()) {
      ValidationResult.Invalid("Password is required.")
    } else if (password.length < 6) {
      ValidationResult.Invalid("Password must be at least 6 characters.")
    } else {
      ValidationResult.Valid
    }
  }

  fun validateRegistrationPassword(password: String): ValidationResult {
    return when {
      password.length < 10 ->
        ValidationResult.Invalid("Use at least 10 characters for strong VPN account security.")
      !password.any { it.isUpperCase() } ->
        ValidationResult.Invalid("Include at least one uppercase letter.")
      !password.any { it.isLowerCase() } ->
        ValidationResult.Invalid("Include at least one lowercase letter.")
      !password.any { it.isDigit() } ->
        ValidationResult.Invalid("Include at least one number.")
      else -> ValidationResult.Valid
    }
  }

  fun validatePasswordConfirmation(password: String, confirm: String): ValidationResult {
    return if (confirm != password) {
      ValidationResult.Invalid("Passwords do not match.")
    } else {
      ValidationResult.Valid
    }
  }
}
