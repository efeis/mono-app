package com.example.mono_backend.dto;

// CREDENTIALS REQUEST DTO
// body of /api/users/register and /api/users/login
public record CredentialsRequest(String username, String password) {}
