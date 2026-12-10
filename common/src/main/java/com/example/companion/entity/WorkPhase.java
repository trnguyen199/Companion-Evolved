package com.example.companion.entity;

/**
 * Internal state machine shared by the long-running work goals (tree chopping,
 * mining and tunnel exploration). It mirrors the phases a player goes through:
 * look at the job, plan a route, walk there, do the work, check the result, and
 * recover instead of freezing when something goes wrong.
 */
public enum WorkPhase {
    IDLE,
    ANALYZE,
    PLAN,
    NAVIGATE,
    EXECUTE,
    VERIFY,
    /** Removing scaffolding and restoring the terrain after the job. */
    CLEANUP,
    RECOVER,
    COMPLETE
}
