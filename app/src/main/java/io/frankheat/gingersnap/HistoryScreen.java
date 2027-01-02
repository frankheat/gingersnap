package io.frankheat.gingersnap;

import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.*;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textview.MaterialTextView;
import java.util.*;
import static io.frankheat.gingersnap.ProxyEngine.Exchange;

/** Owns History presentation, query controls, selection and paging. Session owns persisted traffic. */
final class HistoryScreen {
    private final android.content.Context context;
    private final Session session;
    private final AppSettings preferences;
    private final Actions actions;
    private final ScreenWidgets widgets;
    final LinearLayout view;
    private final android.os.Handler main =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Set<android.app.Dialog> windows = new HashSet<>();
    private final Set<androidx.appcompat.widget.PopupMenu> menus = new HashSet<>();

    private <T extends android.app.Dialog> T own(T dialog) {
        windows.add(dialog);
        dialog.setOnDismissListener(d -> windows.remove(dialog));
        return dialog;
    }

    private androidx.appcompat.widget.PopupMenu own(androidx.appcompat.widget.PopupMenu menu) {
        menus.add(menu);
        menu.setOnDismissListener(m -> menus.remove(menu));
        return menu;
    }

    private record ReadingPosition(long sequence, long time, int offset, int index, long seen) {}

    private ReadingPosition resume;
    private boolean jumping;
    private List<Exchange> committedRows;

    private ReadingPosition position() {
        if (resume != null) return resume;
        if (scrollToResults || historyAdapter.getItemCount() == 0) return null;
        var grid = (GridLayoutManager) historyList.getLayoutManager();
        int index = jumping ? 0 : grid.findFirstVisibleItemPosition();
        if (index < 0 || index >= historyAdapter.getItemCount()) return null;
        View row = grid.findViewByPosition(index);
        if (!jumping && row == null) return null;
        int offset = jumping ? 0 : grid.getDecoratedTop(row) - historyList.getPaddingTop();
        Exchange item = historyAdapter.getCurrentList().get(index);
        return new ReadingPosition(
                item.sequenceNumber(), item.time(), offset, index, jump.seenSequence());
    }

    void leave() {
        if (actions.active()) resume = position();
        jump.leave();
        queryUndo.dismiss();
    }

    void projectChanged() {
        selection.sync(session.projectId());
        closeWindows();
        renderSelection();
    }

    private void closeWindows() {
        queryUndo.dismiss();
        for (var dialog : List.copyOf(windows)) dialog.dismiss();
        windows.clear();
        for (var menu : List.copyOf(menus)) menu.dismiss();
        menus.clear();
    }

    private boolean disposed;
    private RecyclerView historyList;
    private HistoryJump jump;
    private HistoryCardsAdapter historyAdapter;
    private HistoryQuery historyQuery;
    private final SettingsUndo queryUndo = new SettingsUndo();
    private TextInputEditText filter;
    private MaterialTextView historyClearStatus;
    private EmptyStateView historyEmpty;
    private MaterialButton historyFilterAction;
    private HistoryQueryBar historyQueryBar;
    private LinearLayout historySearchRow;
    private ToolSelectionBar historySelectionBar;
    private final HistorySelectionState selection = new HistorySelectionState();
    private java.util.concurrent.CompletableFuture<Session.HistoryClearResult> observedHistoryClear;
    private HistoryQuery displayedHistoryQuery;
    private String displayedHistoryOwner = "";
    private long displayedEpoch;
    private final DelayedStatus loadingStatus = new DelayedStatus();
    private boolean scrollToResults;
    private boolean awaitingFirstPageLayout;
    private long resultRevision;

    interface Actions {
        boolean active();

        void dismissInput();

        void resetChrome();

        int contentHeight();

        void scope();

        void browser();

        void proxySettings();

        void error(String message);

        void open(Exchange exchange);

        void send(Exchange exchange);
    }

    HistoryScreen(
            android.content.Context context,
            Session session,
            AppSettings preferences,
            Actions actions) {
        this.context = context;
        this.session = session;
        this.preferences = preferences;
        this.actions = actions;
        widgets = new ScreenWidgets(context);
        historyQuery = preferences.historyQuery();
        view = buildHistory();
    }

    private void ui(Runnable action) {
        if (android.os.Looper.myLooper() == main.getLooper()) action.run();
        else main.post(action);
    }

    private String getString(int id, Object... args) {
        return context.getString(id, args);
    }

    private void message(String value) {
        actions.error(value);
    }

    boolean hasSelection() {
        return !selection.isEmpty();
    }

    boolean hasRevealedCard() {
        for (int i = 0; i < historyList.getChildCount(); i++)
            if (historyList.getChildAt(i) instanceof HistorySwipeCard card && card.revealed())
                return true;
        return false;
    }

    void clearSearch() {
        filter.setText("");
    }

    View scrollTarget() {
        return historyList;
    }

    void scrollToTop() {
        historyList.stopScroll();
        resume = null;
        jumping = true;
        jump.returnToTop();
        historyList.scrollToPosition(0);
        androidx.core.view.OneShotPreDrawListener.add(historyList, () -> jumping = false);
    }

    void resize(int width) {
        var grid = (GridLayoutManager) historyList.getLayoutManager();
        int columns = width >= widgets.dp(1000) ? 2 : 1;
        if (grid.getSpanCount() != columns) {
            grid.setSpanCount(columns);
            historyList.invalidateItemDecorations();
        }
    }

    void restoreState(android.os.Bundle state) {
        if (state != null) {
            if (session.projectId().equals(state.getString("history_reader_owner"))
                    && session.historyEpoch() == state.getLong("history_reader_epoch")
                    && historyQuery.equals(
                            HistoryPreferences.decode(state.getString("history_reader_options")))) {
                resume =
                        new ReadingPosition(
                                state.getLong("history_reader_id"),
                                state.getLong("history_reader_time"),
                                state.getInt("history_reader_offset"),
                                state.getInt("history_reader_index"),
                                state.getLong("history_reader_seen"));
                filter.setText(state.getString("history_reader_text", ""));
            }
            selection.restore(
                    session.projectId(),
                    state.getString("history_selection_owner"),
                    state.getStringArrayList("history_selection_ids"));
            renderSelection();
        }
    }

    void saveState(android.os.Bundle state) {
        ReadingPosition reading = position();
        if (reading != null) {
            state.putString(
                    "history_reader_owner",
                    displayedHistoryOwner.isEmpty() ? session.projectId() : displayedHistoryOwner);
            state.putLong(
                    "history_reader_epoch",
                    displayedHistoryOwner.isEmpty() ? session.historyEpoch() : displayedEpoch);
            state.putString("history_reader_options", HistoryPreferences.encode(historyQuery));
            state.putString("history_reader_text", filter.getText().toString());
            state.putLong("history_reader_id", reading.sequence());
            state.putLong("history_reader_time", reading.time());
            state.putInt("history_reader_offset", reading.offset());
            state.putInt("history_reader_index", reading.index());
            state.putLong("history_reader_seen", reading.seen());
        }
        // Keep large selections out of Android's saved-state transaction.
        if (selection.size() > 1000) return;
        state.putString("history_selection_owner", selection.owner());
        state.putStringArrayList("history_selection_ids", new ArrayList<>(selection.ids()));
    }

    void dispose() {
        disposed = true;
        loadingStatus.cancel();
        closeWindows();
    }

    private LinearLayout buildHistory() {
        LinearLayout page = widgets.column(0);
        int inset = context.getResources().getDimensionPixelSize(R.dimen.tool_search_inset);
        page.setPadding(inset, inset, inset, inset);
        LinearLayout searchRow = widgets.row();
        historySearchRow = searchRow;
        ToolSearchBar search =
                new ToolSearchBar(context, R.id.history_filter, R.string.ux_search_traffic);
        filter = search.input;
        filter.setContentDescription(getString(R.string.ui_filter_by_url_method_or_status));
        filter.setOnEditorActionListener(
                (v, action, event) -> {
                    if (action == EditorInfo.IME_ACTION_SEARCH) {
                        actions.dismissInput();
                        return true;
                    }
                    return false;
                });
        search.clear.setId(R.id.history_search_clear);
        widgets.watch(
                filter,
                () -> {
                    queryUndo.dismiss();
                    render();
                });
        searchRow.addView(search, new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton filters =
                widgets.iconButton(
                        getString(R.string.history_filters),
                        R.drawable.ic_filter,
                        this::showFilters);
        filters.setId(R.id.history_filters);
        historyFilterAction = filters;
        LinearLayout.LayoutParams filtersParams =
                new LinearLayout.LayoutParams(widgets.dp(48), widgets.dp(48));
        filtersParams.setMarginStart(widgets.dp(8));
        searchRow.addView(filters, filtersParams);
        MaterialButton options =
                widgets.iconButton(
                        getString(R.string.history_options), R.drawable.ic_more, () -> {});
        options.setId(R.id.history_options);
        LinearLayout.LayoutParams optionsParams =
                new LinearLayout.LayoutParams(widgets.dp(48), widgets.dp(48));
        searchRow.addView(options, optionsParams);
        options.setOnClickListener(v -> showOptions(options));
        page.addView(searchRow);
        historySelectionBar =
                new ToolSelectionBar(
                        context,
                        ToolSelectionBar.Source.HISTORY,
                        this::clearSelection,
                        this::selectAll,
                        this::confirmDeleteSelection);
        page.addView(historySelectionBar);
        historyQueryBar =
                new HistoryQueryBar(
                        context, this::applyQuery, this::showFilters, () -> showOptions(options));
        page.addView(historyQueryBar, new LinearLayout.LayoutParams(-1, -2));
        widgets.gap(page, 8);
        historyClearStatus = widgets.text("", 13, false);
        historyClearStatus.setId(R.id.history_clear_status);
        historyClearStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        historyClearStatus.setVisibility(View.GONE);
        historyClearStatus.setPadding(0, 0, 0, widgets.dp(8));
        page.addView(historyClearStatus, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout listBody = new FrameLayout(context);
        page.addView(listBody, new LinearLayout.LayoutParams(-1, 0, 1));
        historyList = new RecyclerView(context);
        historyList.setId(R.id.history_list);
        // RecyclerView saves an index, which becomes stale as captures arrive.
        historyList.setSaveEnabled(false);
        historyList.setLayoutManager(new GridLayoutManager(context, 1));
        historyList.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> {
                    awaitingFirstPageLayout = false;
                    if (r - l != or - ol) historyList.post(() -> resize(historyList.getWidth()));
                });
        historyAdapter =
                new HistoryCardsAdapter(
                        context,
                        preferences,
                        new HistoryCardsAdapter.Actions() {
                            public void click(Exchange exchange) {
                                if (!historyList.isEnabled()) return;
                                if (selection.isEmpty()) actions.open(exchange);
                                else toggleSelection(exchange);
                            }

                            public void select(Exchange exchange) {
                                if (!historyList.isEnabled()) return;
                                toggleSelection(exchange);
                            }

                            public void send(Exchange exchange) {
                                if (!historyList.isEnabled()) return;
                                actions.send(exchange);
                            }

                            public boolean selecting() {
                                return !selection.isEmpty();
                            }

                            public boolean selected(String id) {
                                return selection.contains(id);
                            }
                        });
        historyList.setAdapter(historyAdapter);
        historyList.addItemDecoration(
                new RecyclerView.ItemDecoration() {
                    public void getItemOffsets(
                            android.graphics.Rect out,
                            View view,
                            RecyclerView list,
                            RecyclerView.State state) {
                        if (((GridLayoutManager) list.getLayoutManager()).getSpanCount() > 1) {
                            out.left = widgets.dp(4);
                            out.right = widgets.dp(4);
                        }
                    }
                });
        if (historyList.getItemAnimator() instanceof SimpleItemAnimator animator)
            animator.setSupportsChangeAnimations(false);
        historyList.addOnScrollListener(
                new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                        if (dy >= 0) prefetch();
                    }
                });
        listBody.addView(historyList, new FrameLayout.LayoutParams(-1, -1));
        historyEmpty = new EmptyStateView(context);
        listBody.addView(historyEmpty, new FrameLayout.LayoutParams(-1, -1));
        jump =
                new HistoryJump(
                        listBody,
                        historyList,
                        widgets,
                        () -> {
                            actions.resetChrome();
                            scrollToTop();
                        });
        return page;
    }

    private void toggleSelection(Exchange exchange) {
        queryUndo.dismiss();
        if (!selection.contains(exchange.id())
                && (exchange.state().equals("Pending") || exchange.state().equals("In progress"))) {
            message(getString(R.string.history_pending_selection));
            return;
        }
        actions.dismissInput();
        actions.resetChrome();
        selection.toggle(session.projectId(), exchange.id());
        renderSelection();
    }

    void clearSelection() {
        selection.clear();
        renderSelection();
    }

    private int selectionRevision;
    private boolean allSelected;

    private boolean coversResults() {
        if (selection.isEmpty()) return false;
        var page = session.historySnapshot();
        if (page.hasMore()) return selection.size() == page.total();
        if (page.items().isEmpty()) return false;
        for (var item : page.items()) {
            if (!selection.contains(item.id())
                    && !item.state().equals("Pending")
                    && !item.state().equals("In progress")) return false;
        }
        return true;
    }

    private void selectAll() {
        if (allSelected) {
            clearSelection();
            return;
        }
        String owner = selection.owner();
        var query = session.historySnapshot().query();
        int request = ++selectionRevision;
        session.selectableHistory(owner)
                .whenCompleteAsync(
                        (ids, failure) -> {
                            if (disposed
                                    || !query.equals(session.historySnapshot().query())
                                    || request != selectionRevision
                                    || !owner.equals(session.projectId())) return;
                            if (failure != null) {
                                message("Could not select requests");
                                return;
                            }
                            selection.restore(owner, owner, ids);
                            renderSelection(true);
                        },
                        main::post);
    }

    private void renderSelection() {
        renderSelection(false);
    }

    private void renderSelection(boolean selectedSnapshot) {
        selectionRevision++;
        if (historySelectionBar == null) return;
        boolean active = !selection.isEmpty();
        // A new capture must not change the meaning of the next tap after selecting a snapshot.
        allSelected = active && (selectedSnapshot || coversResults());
        historySelectionBar.render(historySearchRow, selection.size(), allSelected);
        historyQueryBar.lock(active);
        jump.selecting(active);
        historySelectionBar.setRemovalEnabled(session.historyClearProgress() == null);
        if (historyAdapter != null)
            historyAdapter.notifyItemRangeChanged(0, historyAdapter.getItemCount(), "selection");
    }

    private void confirmDeleteSelection() {
        String owner = selection.owner();
        Set<String> ids = selection.ids();
        if (ids.isEmpty()
                || !owner.equals(session.projectId())
                || session.historyClearProgress() != null) return;
        own(new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.history_delete_title)
                        .setMessage(
                                ScreenWidgets.selectedCount(context, ids.size())
                                        + ". "
                                        + getString(R.string.history_delete_confirmation))
                        .setNegativeButton(R.string.ui_cancel, null)
                        .setPositiveButton(
                                R.string.projects_delete,
                                (dialog, which) -> {
                                    if (!owner.equals(session.projectId())) return;
                                    var future = session.deleteHistory(owner, ids);
                                    clearSelection();
                                    observeClear(owner, future);
                                    render();
                                })
                        .create())
                .show();
    }

    private void showFilters() {
        actions.dismissInput();
        own(new HistoryControls(context, historyQuery, this::applyQuery, actions::scope).show());
    }

    private void applyQuery(HistoryQuery query) {
        queryUndo.dismiss();
        if (hasSelection()) clearSelection();
        historyQuery = query;
        preferences.setHistoryQuery(query);
        session.queryHistory(query.withText(filter.getText().toString()));
        render();
    }

    private void showCardLayout() {
        actions.dismissInput();
        BottomSheetDialog dialog = own(new BottomSheetDialog(context));
        LinearLayout content = widgets.column(0);
        BottomSheetDragHandleView handle = new BottomSheetDragHandleView(context);
        content.addView(handle, new LinearLayout.LayoutParams(-1, widgets.dp(32)));
        MaterialToolbar heading = new MaterialToolbar(context);
        heading.setTitle(R.string.history_card_layout);
        heading.setNavigationIcon(R.drawable.ic_close);
        heading.setNavigationIconTint(
                widgets.color(com.google.android.material.R.attr.colorOnSurface));
        heading.setNavigationContentDescription(R.string.ui_close);
        heading.setNavigationOnClickListener(v -> dialog.dismiss());
        content.addView(heading, new LinearLayout.LayoutParams(-1, widgets.dp(56)));
        LinearLayout choices = widgets.column(16);
        choices.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = widgets.scroll(choices);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        choices.addView(widgets.text(getString(R.string.history_layout_minimum), 14, false));
        widgets.gap(choices, 8);
        java.util.Map<
                        HistoryCardLayout.Field,
                        com.google.android.material.checkbox.MaterialCheckBox>
                checks = new java.util.EnumMap<>(HistoryCardLayout.Field.class);
        boolean[] binding = {false};
        Runnable updateEnabled =
                () -> {
                    long count =
                            checks.values().stream()
                                    .filter(android.widget.CompoundButton::isChecked)
                                    .count();
                    for (var check : checks.values())
                        check.setEnabled(count > 1 || !check.isChecked());
                };
        var undo = new SettingsUndo();
        for (var field : HistoryCardLayout.Field.values()) {
            var check = new com.google.android.material.checkbox.MaterialCheckBox(context);
            check.setText(field.label);
            check.setTag(field.name());
            check.setChecked(preferences.historyFields().contains(field));
            check.setMinHeight(widgets.dp(48));
            check.setPadding(widgets.dp(16), 0, widgets.dp(16), 0);
            choices.addView(check, new LinearLayout.LayoutParams(-1, -2));
            checks.put(field, check);
            check.setOnCheckedChangeListener(
                    (button, checked) -> {
                        if (binding[0]) return;
                        undo.dismiss();
                        var selected = preferences.historyFields();
                        if (checked) selected.add(field);
                        else selected.remove(field);
                        if (selected.isEmpty()) {
                            binding[0] = true;
                            button.setChecked(true);
                            binding[0] = false;
                        } else preferences.setHistoryFields(selected);
                        updateEnabled.run();
                        render();
                    });
        }
        updateEnabled.run();
        View divider = new View(context);
        divider.setBackgroundColor(
                widgets.color(com.google.android.material.R.attr.colorOutlineVariant));
        content.addView(divider, new LinearLayout.LayoutParams(-1, widgets.dp(1)));
        MaterialButton reset =
                widgets.button(
                        getString(R.string.history_reset_preferences),
                        true,
                        () -> {
                            var previous = preferences.historyFields();
                            preferences.resetHistoryFields();
                            if (!previous.equals(preferences.historyFields()))
                                undo.show(
                                        content,
                                        () -> {
                                            preferences.setHistoryFields(previous);
                                            binding[0] = true;
                                            checks.forEach(
                                                    (field, check) ->
                                                            check.setChecked(
                                                                    previous.contains(field)));
                                            binding[0] = false;
                                            updateEnabled.run();
                                            render();
                                        });
                            binding[0] = true;
                            for (var field : checks.keySet())
                                checks.get(field).setChecked(field.enabled);
                            binding[0] = false;
                            updateEnabled.run();
                            render();
                        });
        reset.setId(R.id.history_layout_reset);
        reset.setIconResource(R.drawable.ic_restart_alt);
        reset.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        reset.setIconGravity(MaterialButton.ICON_GRAVITY_START);
        reset.setPadding(widgets.dp(20), 0, widgets.dp(20), 0);
        content.addView(reset, new LinearLayout.LayoutParams(-1, widgets.dp(56)));
        dialog.setContentView(content);
        content.setLayoutParams(
                new FrameLayout.LayoutParams(-1, (int) (actions.contentHeight() * .86)));
        dialog.show();
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
    }

    private void confirmClear() {
        if (session.historyClearProgress() != null) return;
        String owner = session.projectId();
        own(new MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.ui_clear_history_542310)
                        .setMessage(
                                R.string.ui_requests_in_progress_and_pending_requests_will_be_kept)
                        .setNegativeButton(R.string.ui_cancel, null)
                        .setPositiveButton(
                                R.string.ui_clear,
                                (d, w) -> {
                                    if (!owner.equals(session.projectId())) return;
                                    observeClear(owner, session.clearHistory());
                                    render();
                                })
                        .create())
                .show();
    }

    private void observeClear(
            String owner,
            java.util.concurrent.CompletableFuture<Session.HistoryClearResult> future) {
        if (future == null || future == observedHistoryClear) return;
        observedHistoryClear = future;
        future.whenComplete(
                (result, error) ->
                        ui(
                                () -> {
                                    if (!disposed && owner.equals(session.projectId())) {
                                        message(
                                                error == null
                                                        ? getString(
                                                                R.string.history_deleted_count,
                                                                result.requests())
                                                        : error.getMessage());
                                        render();
                                    }
                                }));
    }

    void render() {
        if (disposed) return;
        if (selection.sync(session.projectId())) renderSelection();
        if (historySelectionBar != null)
            historySelectionBar.setRemovalEnabled(session.historyClearProgress() == null);
        if (historyAdapter == null || !actions.active() || session.projectId().isEmpty()) return;
        String query = filter.getText().toString();
        historyQueryBar.render(historyQuery);
        int activeFilters = HistoryQueryPresentation.active(historyQuery).size();
        String filterLabel =
                activeFilters == 0
                        ? getString(R.string.history_filters)
                        : context.getResources()
                                .getQuantityString(
                                        R.plurals.ux_active_filters, activeFilters, activeFilters);
        historyFilterAction.setContentDescription(filterLabel);
        historyFilterAction.setTooltipText(filterLabel);
        ScreenWidgets.filterStyle(historyFilterAction, activeFilters != 0);
        if (!session.projectId().equals(displayedHistoryOwner))
            session.queryHistory(historyQuery.withText(query));
        else session.searchHistory(query);
        HistoryFeed.Snapshot snapshot = session.historySnapshot();
        boolean reset =
                !session.projectId().equals(displayedHistoryOwner)
                        || displayedEpoch != session.historyEpoch();
        boolean changed = !snapshot.query().equals(displayedHistoryQuery);
        if (reset || changed) {
            loadingStatus.cancel();
            historyEmpty.setVisibility(View.GONE);
            if (!displayedHistoryOwner.isEmpty()) resume = null;
            displayedHistoryOwner = session.projectId();
            displayedEpoch = session.historyEpoch();
            displayedHistoryQuery = snapshot.query();
            committedRows = null;
            jump.reset();
            scrollToResults = true;
            setResultsEnabled(false);
            if (reset) historyAdapter.submitList(null);
        }
        historyAdapter.layout(preferences.historyFields());
        boolean pending = snapshot.items().isEmpty() && snapshot.loading();
        long revision = ++resultRevision;
        if (pending) {
            setResultsEnabled(false);
            loadingStatus.start(
                    () -> {
                        if (!session.historySnapshot().loading()) return;
                        historyList.setVisibility(View.INVISIBLE);
                        historyEmpty.show(
                                R.string.ux_loading_history,
                                R.string.ux_loading_history_body,
                                0,
                                null);
                        historyEmpty.setVisibility(View.VISIBLE);
                    });
        } else {
            loadingStatus.cancel();
            if (waitForReadingPosition(snapshot)) return;
            historyAdapter.submitList(
                    snapshot.items(),
                    () -> {
                        if (disposed || revision != resultRevision) return;
                        setResultsEnabled(true);
                        historyList.setVisibility(
                                snapshot.items().isEmpty() ? View.INVISIBLE : View.VISIBLE);
                        boolean returning = resume != null && actions.active();
                        if (returning) {
                            var saved = resume;
                            resume = null;
                            int index = findPosition(snapshot.items(), saved);
                            if (index >= 0) {
                                scrollToResults = false;
                                jump.restore(saved.seen(), index == 0 && saved.offset() == 0);
                                ((GridLayoutManager) historyList.getLayoutManager())
                                        .scrollToPositionWithOffset(index, saved.offset());
                            }
                        }
                        if (scrollToResults) {
                            scrollToResults = false;
                            // RecyclerView still reports the previous query's visible rows until
                            // layout.
                            awaitingFirstPageLayout = true;
                            historyList.scrollToPosition(0);
                        }
                        if (actions.active() && (committedRows != snapshot.items() || returning)) {
                            committedRows = snapshot.items();
                            jump.committed(snapshot);
                        }
                        prefetch();
                    });
        }
        observeClear(session.projectId(), session.historyClearFuture());
        var clearing = session.historyClearProgress();
        historyClearStatus.setVisibility(clearing == null ? View.GONE : View.VISIBLE);
        if (clearing != null) {
            String label =
                    clearing.phase() == Session.ClearPhase.WAITING
                            ? getString(R.string.history_clear_waiting)
                            : clearing.phase() == Session.ClearPhase.RECORDS
                                    ? getString(R.string.history_clearing)
                                    : getString(
                                            R.string.history_freeing_storage,
                                            clearing.itemsTotal() == 0
                                                    ? 100
                                                    : 100
                                                            * clearing.itemsDone()
                                                            / clearing.itemsTotal());
            if (!label.contentEquals(historyClearStatus.getText()))
                historyClearStatus.setText(label);
        }
        if (pending) return;
        if (snapshot.items().isEmpty()) historyList.setVisibility(View.INVISIBLE);
        historyEmpty.setVisibility(snapshot.items().isEmpty() ? View.VISIBLE : View.GONE);
        if (!snapshot.query().unfiltered())
            historyEmpty.show(
                    R.string.ux_history_filtered_title,
                    R.string.ux_history_filtered_body,
                    R.string.ux_clear_search_filters,
                    () -> {
                        actions.dismissInput();
                        String text = filter.getText().toString();
                        HistoryQuery previous = historyQuery;
                        filter.setText("");
                        applyQuery(HistoryQueryPresentation.clear(previous));
                        queryUndo.show(
                                historySearchRow,
                                "Search and filters cleared",
                                () -> {
                                    filter.setText(text);
                                    filter.setSelection(text.length());
                                    applyQuery(previous);
                                });
                    });
        else if (!session.proxyEnabled())
            historyEmpty.show(
                    R.string.ux_proxy_off_title,
                    R.string.ux_proxy_off_body,
                    R.string.ux_proxy_settings,
                    actions::proxySettings);
        else
            historyEmpty.show(
                    R.string.ux_history_empty_title,
                    R.string.ux_history_empty_body,
                    R.string.ux_open_browser,
                    actions::browser);
    }

    private void setResultsEnabled(boolean enabled) {
        if (historyList.isEnabled() == enabled) return;
        historyList.setEnabled(enabled);
        historyList.setImportantForAccessibility(
                enabled
                        ? View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        : View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    private static int findPosition(List<Exchange> rows, ReadingPosition saved) {
        for (int i = 0; i < rows.size(); i++)
            if (rows.get(i).sequenceNumber() == saved.sequence()) return i;
        return -1;
    }

    // Incoming rows can push the entire viewport out of the loaded window. Keep displaying
    // the old list until the page containing the reader's row (and its neighbours) is ready.
    private boolean waitForReadingPosition(HistoryFeed.Snapshot snapshot) {
        var rows = snapshot.items();
        if (!snapshot.hasMore() || rows.isEmpty()) return false;
        var query = snapshot.query();
        if (resume == null) {
            if (scrollToResults
                    || jumping
                    || rows == committedRows
                    || query.ascending
                    || (query.sort != HistoryQuery.Sort.TIME && query.sort != HistoryQuery.Sort.ID))
                return false;
            var current = position();
            if (current == null || current.index() == 0) return false;
            if (current.index()
                            + historyList.getChildCount()
                            + Math.max(0, snapshot.lastSequence() - current.seen())
                    < rows.size()) return false;
            int index = findPosition(rows, current);
            if (index >= 0 && index + historyList.getChildCount() < rows.size()) return false;
            resume = current;
        }
        int index = findPosition(rows, resume);
        if (index >= 0) {
            if (index + Math.max(15, historyList.getChildCount()) < rows.size()) return false;
        } else {
            // Stop if the query no longer contains this row, e.g. after a status change.
            Exchange last = rows.get(rows.size() - 1);
            if (!query.ascending && query.sort == HistoryQuery.Sort.TIME) {
                if (last.time() < resume.time()
                        || last.time() == resume.time()
                                && last.sequenceNumber() <= resume.sequence()) return false;
            } else if (rows.size()
                    > resume.index() + Math.max(0, snapshot.lastSequence() - resume.seen()))
                return false;
        }
        return session.loadMoreHistory();
    }

    private void prefetch() {
        if (awaitingFirstPageLayout
                || historyList == null
                || !historyList.isEnabled()
                || !historyList.isShown()
                || historyAdapter.getItemCount() == 0) return;
        var layout = (LinearLayoutManager) historyList.getLayoutManager();
        if (layout.findLastVisibleItemPosition() >= historyAdapter.getItemCount() - 15)
            session.loadMoreHistory();
    }

    private void showOptions(View options) {
        androidx.appcompat.widget.PopupMenu menu =
                own(new androidx.appcompat.widget.PopupMenu(context, options));
        HistoryCardLayout.Field sortedField =
                historyQuery.sort == HistoryQuery.Sort.TIME
                        ? HistoryCardLayout.Field.DATE
                        : HistoryCardLayout.Field.valueOf(historyQuery.sort.name());
        android.view.SubMenu sorting =
                menu.getMenu()
                        .addSubMenu(
                                0,
                                R.id.history_sort,
                                0,
                                getString(
                                        R.string.history_sort_current,
                                        getString(sortedField.label)));
        for (var field : HistoryCardLayout.Field.values()) {
            HistoryQuery.Sort key =
                    field == HistoryCardLayout.Field.DATE
                            ? HistoryQuery.Sort.TIME
                            : HistoryQuery.Sort.valueOf(field.name());
            if (preferences.historyFields().contains(field) || key == historyQuery.sort)
                sorting.add(
                                R.id.history_sort_fields,
                                View.generateViewId(),
                                field.ordinal(),
                                field.label)
                        .setCheckable(true)
                        .setChecked(key == historyQuery.sort)
                        .setOnMenuItemClickListener(
                                item -> {
                                    applyQuery(
                                            new HistoryQuery.Builder(historyQuery)
                                                    .order(key, historyQuery.ascending)
                                                    .build());
                                    return true;
                                });
        }
        sorting.setGroupCheckable(R.id.history_sort_fields, true, true);
        menu.getMenu()
                .add(
                        0,
                        R.id.history_order,
                        1,
                        getString(
                                R.string.history_order_current,
                                getString(
                                        historyQuery.ascending
                                                ? R.string.history_ascending
                                                : R.string.history_descending)));
        menu.getMenu().add(0, R.id.history_card_layout, 2, R.string.history_card_layout);
        androidx.core.view.MenuCompat.setGroupDividerEnabled(menu.getMenu(), true);
        menu.getMenu()
                .add(1, R.id.history_clear, 3, R.string.ui_clear_history)
                .setIcon(R.drawable.ic_delete)
                .setEnabled(session.historyClearProgress() == null);
        menu.setOnMenuItemClickListener(
                item -> {
                    if (item.getItemId() == R.id.history_order) {
                        applyQuery(
                                new HistoryQuery.Builder(historyQuery)
                                        .order(historyQuery.sort, !historyQuery.ascending)
                                        .build());
                        return true;
                    }
                    if (item.getItemId() == R.id.history_card_layout) {
                        showCardLayout();
                        return true;
                    }
                    if (item.getItemId() != R.id.history_clear) return false;
                    confirmClear();
                    return true;
                });
        menu.show();
    }
}
