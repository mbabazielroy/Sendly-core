package io.sendly.access;

import java.util.UUID;

record Actor(UUID id, String email, String role, long revision) implements java.io.Serializable {}
