package ru.mcs.genus.security;

import java.util.UUID;

public record InvitationInfo(int treeId, String role, UUID personGuid, String treeName) {
}
