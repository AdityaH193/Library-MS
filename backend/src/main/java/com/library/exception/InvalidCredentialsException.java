package com.library.exception;

/**
 * Thrown when a login attempt fails.
 *
 * <p>One exception for every cause - unknown email, wrong password, suspended
 * account - and one identical message. Distinguishing them would turn the login
 * endpoint into an account-enumeration oracle: an attacker could discover which
 * addresses are registered simply by reading the error.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
