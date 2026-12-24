package com.drehverschluss.tradescope.platform.services;

import java.util.List;

/** The server config. Only valid while a world is loaded. */
public interface IConfigHelper {
    boolean rerollEnabled();

    /** Ids of professions and entity types whose offers cannot be rolled again. */
    List<? extends String> rerollExcluded();

    /** Is the editor only for operators, and not for everyone in creative mode? */
    boolean editorOperatorsOnly();

    /** Tell somebody who clicks a busy merchant who is trading there? */
    boolean tellsWhoTrades();

    /** Tell somebody who trades that another player is waiting? */
    boolean tellsWhoWaits();

    /** Can players trade with each other? */
    boolean swapsEnabled();

    /** How far apart two players may be for asking and trading, in blocks. */
    double swapDistance();

    /** Ticks until somebody can ask a player again who has declined. */
    int declinePauseTicks();

    /** Ticks without any change before a trade between players can be confirmed. */
    int swapQuietTicks();

    /** Can the two players write to each other during a trade? */
    boolean swapChat();

    /** Which items players have exchanged goes into the log of the server? What they say never does. */
    boolean logsSwaps();

    /** Does damage end a trade between players? */
    boolean damageEndsSwaps();
}
