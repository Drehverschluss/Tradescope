package com.drehverschluss.tradescope.platform.services;

import java.util.List;

/** The server config. Only valid while a world is loaded. */
public interface IConfigHelper {
    boolean rerollEnabled();

    /** Ids of professions and entity types whose offers cannot be rolled again. */
    List<? extends String> rerollExcluded();

    /** Is the editor only for operators, and not for everyone in creative mode? */
    boolean editorOperatorsOnly();
}
