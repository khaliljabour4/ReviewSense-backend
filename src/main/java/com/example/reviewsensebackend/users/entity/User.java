package com.example.reviewsensebackend.users.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.example.reviewsensebackend.audit.entity.AuditEvent;
import com.example.reviewsensebackend.auth.entity.EmailVerificationToken;
import com.example.reviewsensebackend.auth.entity.PasswordResetToken;
import com.example.reviewsensebackend.auth.entity.RefreshToken;
import com.example.reviewsensebackend.memberships.entity.Membership;
import com.example.reviewsensebackend.notifications.entity.Notification;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Email
    @NotBlank
    @Column(nullable = false, unique = true, length = 320)
    private String email;

    @NotBlank
    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @NotBlank
    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "first_name", length = 80)
    private String firstName;

    @Column(name = "last_name", length = 80)
    private String lastName;

    @Column(name = "company_name", length = 160)
    private String companyName;

    @Column(nullable = false)
    private boolean enabled = true;

    @Enumerated(EnumType.STRING)
    @Column(name = "global_role", nullable = false)
    private GlobalRole globalRole = GlobalRole.USER;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(mappedBy = "user")
    private Set<RefreshToken> refreshTokens = new HashSet<>();

    @OneToMany(mappedBy = "user")
    private Set<EmailVerificationToken> emailVerificationTokens = new HashSet<>();

    @OneToMany(mappedBy = "user")
    private Set<PasswordResetToken> passwordResetTokens = new HashSet<>();

    @OneToMany(mappedBy = "user")
    private Set<Membership> memberships = new HashSet<>();

    @OneToMany(mappedBy = "recipient")
    private Set<Notification> notifications = new HashSet<>();

    @OneToMany(mappedBy = "actor")
    private Set<AuditEvent> auditEvents = new HashSet<>();

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
        if (globalRole == null) {
            globalRole = GlobalRole.USER;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public User(String email, String passwordHash, String fullName) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        String normalized = fullName == null ? "" : fullName.trim();
        int separator = normalized.indexOf(' ');
        this.firstName = separator < 0 ? normalized : normalized.substring(0, separator);
        this.lastName = separator < 0 ? "" : normalized.substring(separator + 1).trim();
    }

    public User(String email, String passwordHash, String firstName, String lastName) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.firstName = firstName;
        this.lastName = lastName;
        this.fullName = (firstName + " " + lastName).trim();
    }

    public User(String email, String passwordHash, String firstName, String lastName, String companyName) {
        this(email, passwordHash, firstName, lastName);
        this.companyName = companyName;
    }

    public String getFirstName() {
        if (firstName != null) return firstName;
        if (fullName == null || fullName.isBlank()) return "";
        return fullName.trim().split("\\s+", 2)[0];
    }

    public String getLastName() {
        if (lastName != null) return lastName;
        if (fullName == null) return "";
        String[] parts = fullName.trim().split("\\s+", 2);
        return parts.length > 1 ? parts[1] : "";
    }
}
