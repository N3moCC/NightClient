package dev.nightclient.ui.action;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Central registry for declarative UI actions.
 *
 * <p>Replaces monolithic {@code if ("...".equals(action))} chains inside {@code SkinView} and
 * throws on duplicate registration so conflicting handlers cannot silently shadow one another.
 */
public final class UiActionRegistry {

  private static final class PrefixEntry {
    final String prefix;
    final UiActionHandler handler;

    PrefixEntry(String prefix, UiActionHandler handler) {
      this.prefix = prefix;
      this.handler = handler;
    }
  }

  private final Map<String, UiActionHandler> exact = new LinkedHashMap<String, UiActionHandler>();
  private final List<PrefixEntry> prefixes = new ArrayList<PrefixEntry>();

  public UiActionRegistry register(String action, UiActionHandler handler) {
    if (action == null || action.isEmpty() || handler == null) {
      throw new IllegalArgumentException("Action and handler must be non-null/non-empty");
    }
    if (exact.put(action, handler) != null) {
      throw new IllegalStateException("Duplicate UI action handler registered for: " + action);
    }
    return this;
  }

  public UiActionRegistry registerPrefix(String prefix, UiActionHandler handler) {
    if (prefix == null || prefix.isEmpty() || handler == null) {
      throw new IllegalArgumentException("Prefix and handler must be non-null/non-empty");
    }
    for (PrefixEntry existing : prefixes) {
      if (existing.prefix.equals(prefix)) {
        throw new IllegalStateException("Duplicate UI action prefix registered for: " + prefix);
      }
    }
    prefixes.add(new PrefixEntry(prefix, handler));
    return this;
  }

  public UiActionRegistry registerModule(UiFeatureModule module) {
    if (module == null) throw new IllegalArgumentException("Module must be non-null");
    module.registerActions(this);
    return this;
  }

  public boolean dispatch(String action, UiActionContext context) {
    if (action == null || action.isEmpty()) return false;
    UiActionHandler direct = exact.get(action);
    if (direct != null) {
      return direct.handle(action, "", context);
    }
    for (int i = 0, n = prefixes.size(); i < n; i++) {
      PrefixEntry entry = prefixes.get(i);
      if (action.startsWith(entry.prefix)) {
        return entry.handler.handle(action, action.substring(entry.prefix.length()), context);
      }
    }
    return false;
  }

  public Set<String> exactActions() {
    return Collections.unmodifiableSet(exact.keySet());
  }

  public int handlerCount() {
    return exact.size() + prefixes.size();
  }
}
