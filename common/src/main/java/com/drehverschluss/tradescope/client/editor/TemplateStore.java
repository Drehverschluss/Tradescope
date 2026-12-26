package com.drehverschluss.tradescope.client.editor;

import com.drehverschluss.tradescope.wanted.Template;
import com.google.gson.JsonObject;
import java.util.List;

/** Where the templates of a window with conditions are kept. The window only knows this, whoever opens it decides where they are and who may change them. */
public interface TemplateStore {
    /** By name. */
    List<Template> all();

    /** @param overwrite the player knows that there is one with this name */
    void save(String name, JsonObject with, boolean overwrite);

    void delete(Template template);
}
