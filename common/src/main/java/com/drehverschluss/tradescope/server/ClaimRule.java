package com.drehverschluss.tradescope.server;

/** Who may place a stall on the claims of a party. */
public enum ClaimRule {
    /** Everybody on the chunks they have brought into the party, its owner on all of them: whoever leaves the party still has the stall on the own land. */
    OWN_CHUNKS,
    PARTY_OWNER,
    EVERYONE
}
