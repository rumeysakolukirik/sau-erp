package com.sau.erp.party.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_contact")
public class PartyContact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private Party party;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(length = 30)
    private String phone;

    @Column(length = 200)
    private String email;

    protected PartyContact() {
    }

    public PartyContact(String fullName, String jobTitle, String phone, String email) {
        this.fullName = fullName;
        this.jobTitle = jobTitle;
        this.phone = phone;
        this.email = email;
    }

    void attachTo(Party party) {
        this.party = party;
    }

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public String getJobTitle() { return jobTitle; }
    public String getPhone() { return phone; }
    public String getEmail() { return email; }
}
