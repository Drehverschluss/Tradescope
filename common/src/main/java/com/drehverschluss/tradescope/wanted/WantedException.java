package com.drehverschluss.tradescope.wanted;

/** Conditions that cannot be used. The entry they stand in is left out. */
public final class WantedException extends Exception {
    /** What they are about is not there, a mod or everything in a tag: nobody hears about it. Null if there is a mistake. */
    private final String missing;
    private final String key;
    private final transient Object[] args;

    private WantedException(String missing, String key, String english, Object... args) {
        super(english, null, false, false);
        this.missing = missing;
        this.key = key;
        this.args = args;
    }

    /** @param key below "tradescope.file.", @param english only with %s */
    static WantedException wrong(String key, String english, Object... args) {
        return new WantedException(null, key, english, args);
    }

    static WantedException missing(String mod) {
        return new WantedException(mod, "missing_mod", "belongs to the mod %s, which isn't installed", mod);
    }

    /** A group like "jewelry" that is empty because no mod with something for it is there. */
    static WantedException empty(String tag) {
        return new WantedException(tag, "empty_tag", "nothing is in the item tag %s at the moment", tag);
    }

    public String missing() {
        return missing;
    }

    public String key() {
        return key;
    }

    /** With %s for the arguments. */
    public String english() {
        return super.getMessage();
    }

    public Object[] args() {
        return args;
    }

    @Override
    public String getMessage() {
        return String.format(english(), args);
    }
}
