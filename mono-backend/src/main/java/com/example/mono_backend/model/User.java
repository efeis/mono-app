// USER ENTITY
// represents a user account in the database
package com.example.mono_backend.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class User {

    @Id 
    @GeneratedValue(strategy = GenerationType.IDENTITY) 
    private Long id;

    // COLUMNS:
    @Column(nullable = false, unique = true) // required and unique
    private String username;

    @Column(nullable = false) // bcrypt hash (legacy rows may still be plain text until next login)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) // never serialized into a response
    private String password;

    @Column // optional field
    private String fullName;

    @Column(unique = true) // optional but unique if provided
    private String email;

    @Column(length = 500) // longer text field for bio
    private String bio;

    // CONSTRUCTORS:
    public User() {} // required by JPA

    public User(String username, String password) {
        this.username = username;
        this.password = password;
    }

    // getters and setters
    public Long getId() { return id; }

    public String getUsername() { return username; }

    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }

    public void setPassword(String password) { this.password = password; }

    public String getFullName() { return fullName; }

    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }

    public void setEmail(String email) { this.email = email; }

    public String getBio() { return bio; }

    public void setBio(String bio) { this.bio = bio; }
}
