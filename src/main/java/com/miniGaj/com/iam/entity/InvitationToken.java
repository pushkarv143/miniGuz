package com.miniGaj.com.iam.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "invitation_tokens")
public class InvitationToken extends OneTimeToken {

	private Long createdBy;
}
