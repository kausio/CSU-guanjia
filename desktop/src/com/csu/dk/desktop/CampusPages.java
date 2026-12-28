package com.csu.dk.desktop;

import com.csu.dk.classroom.ClassroomClient;
import com.csu.dk.classroom.ClassroomParser;
import com.csu.dk.core.HttpSession;
import com.csu.dk.ecard.EcardClient;
import com.csu.dk.ecard.EcardParser;
import com.csu.dk.library.LibraryClient;
import com.csu.dk.library.LibraryParser;
import com.csu.dk.mail.MailClient;
import com.csu.dk.mail.MailParser;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** 校园生活页面：校园卡、空教室、邮箱、图书借阅。 */
final class CampusPages {

    private CampusPages() {
    }

    // ==================================================================
    // 校园卡
    // ==================================================================

    static final class CardPage extends JPanel {
        private final DesktopPrefs prefs;
        private javax.swing.JLabel balanceLabel;
        private javax.swing.JLabel unsettledLabel;
        private javax.swing.JLabel updatedLabel;
        private javax.swing.JLabel idLabel;
        private javax.swing.JLabel statusBadgeHolder;

        CardPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.FlatButton refresh = Ui.iconTextButton(Ui.Icon.REFRESH, "刷新余额", true);
            refresh.addActionListener(event -> refreshBalance());
            page.add(Ui.header("校园卡", "余额查询 · 数据来自校园卡系统", refresh), BorderLayout.NORTH);

            Ui.RoundPanel card = new Ui.RoundPanel(18);
            card.setLayout(new BorderLayout(0, 14));
            card.setBorder(BorderFactory.createEmptyBorder(24, 26, 24, 26));
            card.setFill(Theme.brandSoft());

            JPanel top = new JPanel(new BorderLayout());
            top.setOpaque(false);
            javax.swing.JLabel title = new javax.swing.JLabel("中南大学 · 校园卡");
            title.setFont(Ui.font(13, true));
            title.setForeground(Theme.TEXT2);
            top.add(title, BorderLayout.WEST);
            statusBadgeHolder = new javax.swing.JLabel("");
            top.add(statusBadgeHolder, BorderLayout.EAST);
            card.add(top, BorderLayout.NORTH);

            JPanel middle = new JPanel(new BorderLayout(0, 6));
            middle.setOpaque(false);
            balanceLabel = new javax.swing.JLabel(balanceText());
            balanceLabel.setFont(Ui.display(38));
            balanceLabel.setForeground(Theme.TEXT);
            middle.add(balanceLabel, BorderLayout.NORTH);
            JPanel meta = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 0));
            meta.setOpaque(false);
            idLabel = Ui.subtitle(idText());
            updatedLabel = Ui.hint(updatedText());
            unsettledLabel = Ui.hint("");
            meta.add(idLabel);
            meta.add(updatedLabel);
            meta.add(unsettledLabel);
            middle.add(meta, BorderLayout.CENTER);
            card.add(middle, BorderLayout.CENTER);

            JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            bottom.setOpaque(false);
            Ui.FlatButton auto = Ui.secondary("用统一身份认证登录");
            auto.addActionListener(event -> autoLogin());
            Ui.FlatButton paste = Ui.secondary("粘贴令牌");
            paste.addActionListener(event -> pasteTokenDialog());
            bottom.add(auto);
            bottom.add(paste);
            card.add(bottom, BorderLayout.SOUTH);

            JPanel wrapper = new JPanel(new BorderLayout());
            wrapper.setOpaque(false);
            wrapper.add(card, BorderLayout.NORTH);

            Ui.RoundPanel hintCard = Ui.card();
            hintCard.add(Ui.title("说明"), BorderLayout.NORTH);
            hintCard.add(Ui.hint("余额来自校园卡官方接口，仅在本机保存最近一次结果；没有消费记录接口时不会显示消费统计。"),
                    BorderLayout.CENTER);
            wrapper.add(javax.swing.Box.createVerticalStrut(Ui.GAP), BorderLayout.CENTER);
            wrapper.add(hintCard, BorderLayout.SOUTH);
            page.add(wrapper, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        private String balanceText() {
            String balance = prefs.get("card.balance", "");
            return balance.isEmpty() ? "¥ —" : "¥ " + balance;
        }

        private String idText() {
            List<String> accounts = prefs.accounts();
            return accounts.isEmpty() ? "未绑定学号" : "学号 " + Shell.maskId(accounts.get(0));
        }

        private String updatedText() {
            String updated = prefs.get("card.updated", "");
            return updated.isEmpty() ? "尚未查询" : "更新于 " + updated;
        }

        private void refreshBalance() {
            String token = prefs.getSecret("card.token");
            if (token == null || token.isEmpty()) {
                Ui.toast(this, "还没有登录，请先登录或粘贴令牌", "warning");
                return;
            }
            balanceLabel.setText("查询中…");
            Ui.async(() -> new EcardClient(new HttpSession()).fetchCurrentCard(token),
                    json -> {
                        EcardParser.CardInfo parsed = EcardParser.parse(json);
                        if (parsed == null || !parsed.ok) {
                            balanceLabel.setText(balanceText());
                            Ui.toast(this, "接口返回：" + (parsed == null ? "异常" : parsed.message),
                                    "error");
                            return;
                        }
                        String updated = new SimpleDateFormat("MM-dd HH:mm").format(new Date());
                        String balance = parsed.balanceYuan();
                        prefs.set("card.balance", balance);
                        prefs.set("card.updated", updated);
                        balanceLabel.setText("¥ " + balance);
                        updatedLabel.setText("更新于 " + updated);
                        unsettledLabel.setText("待结算 ¥" + parsed.unsettledYuan());
                        Ui.toast(this, "余额已更新", "success");
                    },
                    error -> {
                        balanceLabel.setText(balanceText());
                        Ui.toast(this, "查询失败：" + Ui.describe(error), "error");
                    });
        }

        private void autoLogin() {
            String[] account = resolveAccount(prefs);
            if (account == null) {
                Ui.toast(this, "请先在打卡页保存账号与密码", "warning");
                return;
            }
            if (!com.csu.dk.core.CasGuard.canAttempt(account[0])) {
                Ui.toast(this, com.csu.dk.core.CasGuard.cooldownMessage(account[0]), "warning");
                return;
            }
            Ui.toast(this, "正在用统一身份认证登录…", "info");
            Ui.async(() -> com.csu.dk.ecard.EcardAutoLogin.login(account[0], account[1]),
                    token -> {
                        if (token == null || token.isEmpty()) {
                            Ui.toast(this, "登录失败：" + com.csu.dk.ecard.EcardAutoLogin.lastError(),
                                    "error");
                            return;
                        }
                        prefs.setSecret("card.token", token);
                        refreshBalance();
                    },
                    error -> Ui.toast(this, "登录异常：" + Ui.describe(error), "error"));
        }

        private void pasteTokenDialog() {
            Ui.TextInput input = Ui.input("synjones-auth 令牌");
            input.setPreferredSize(new Dimension(360, 38));
            int result = javax.swing.JOptionPane.showConfirmDialog(this,
                    new Object[]{Ui.subtitle("从浏览器地址栏复制 synjones-auth 的值"), input},
                    "粘贴令牌", javax.swing.JOptionPane.OK_CANCEL_OPTION,
                    javax.swing.JOptionPane.PLAIN_MESSAGE);
            if (result != javax.swing.JOptionPane.OK_OPTION) {
                return;
            }
            String token = EcardParser.extractToken(input.getText());
            if (token.isEmpty()) {
                Ui.toast(this, "令牌格式不正确", "warning");
                return;
            }
            prefs.setSecret("card.token", token);
            refreshBalance();
        }
    }

    // ==================================================================
    // 空教室
    // ==================================================================

    static final class ClassroomPage extends JPanel {
        private static final String[][] FALLBACK_BUILDINGS = {
                {"潇湘校区 · A座", "d719c255-d83e-3564-92d6-de1971dbb759"},
                {"潇湘校区 · B座", "aa1c8e1c-69a3-3b2a-b42e-43e58952c040"},
                {"潇湘校区 · C座", "a8c6d522-2920-3438-b453-50124847e7d5"},
                {"潇湘校区 · D座", "c6b3bc89-1ca7-3ad6-b87b-e2337f77ab28"},
        };

        private final DesktopPrefs prefs;
        private final JPanel results = new JPanel();
        private final javax.swing.JComboBox<String> buildingCombo = Ui.combo(new String[0]);
        private final javax.swing.JComboBox<String> periodCombo = Ui.combo(new String[]{
                "全部节次", "全天无课",
                "第 1 节", "第 2 节", "第 3 节", "第 4 节",
                "第 5 节", "第 6 节", "第 7 节", "第 8 节",
                "第 9 节", "第 10 节", "第 11 节", "第 12 节"
        });
        private final Ui.TextInput keywordField = Ui.input("搜索教室编号（如 301）", 170);
        private final JLabel summaryLabel = Ui.hint("今日实时教室占用 · 选择教学楼后点击「查询」");
        private List<ClassroomParser.Building> buildings = new ArrayList<>();
        private String[] buildingIds = new String[0];
        private ClassroomParser.DaySchedule schedule;

        ClassroomPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            applyFallbackBuildings();
            build();
            loadBuildings();
        }

        private void applyFallbackBuildings() {
            List<String> ids = new ArrayList<>();
            buildingCombo.removeAllItems();
            for (String[] item : FALLBACK_BUILDINGS) {
                buildingCombo.addItem(item[0]);
                ids.add(item[1]);
            }
            buildingIds = ids.toArray(new String[0]);
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.FlatButton queryBtn = Ui.iconTextButton(Ui.Icon.SEARCH, "查询空教室", true);
            queryBtn.addActionListener(event -> query());
            page.add(Ui.header("空教室", "实时查询今日各教学楼空闲教室（数据来自学校教室系统）", queryBtn),
                    BorderLayout.NORTH);

            Ui.RoundPanel filter = Ui.card();
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
            row.setOpaque(false);
            row.add(Ui.subtitle("教学楼"));
            buildingCombo.setPreferredSize(new Dimension(200, 34));
            row.add(buildingCombo);
            row.add(Ui.subtitle("节次"));
            periodCombo.setPreferredSize(new Dimension(112, 34));
            periodCombo.addActionListener(event -> {
                if (schedule != null) {
                    render();
                }
            });
            row.add(periodCombo);
            row.add(Ui.subtitle("教室"));
            keywordField.setPreferredSize(new Dimension(160, 34));
            keywordField.addActionListener(event -> {
                if (schedule != null) {
                    render();
                } else {
                    query();
                }
            });
            row.add(keywordField);
            Ui.FlatButton refreshBtn = Ui.secondary("刷新");
            refreshBtn.addActionListener(event -> query());
            row.add(refreshBtn);
            filter.add(row, BorderLayout.CENTER);

            JPanel center = new JPanel(new BorderLayout(0, Ui.GAP));
            center.setOpaque(false);
            center.add(filter, BorderLayout.NORTH);

            results.setOpaque(false);
            results.setLayout(new javax.swing.BoxLayout(results, javax.swing.BoxLayout.Y_AXIS));
            Ui.RoundPanel listCard = Ui.card();
            JPanel listHead = new JPanel(new BorderLayout());
            listHead.setOpaque(false);
            listHead.add(Ui.title("今日空教室列表"), BorderLayout.WEST);
            listHead.add(summaryLabel, BorderLayout.EAST);
            listCard.add(listHead, BorderLayout.NORTH);
            listCard.add(Ui.listScroll(results), BorderLayout.CENTER);
            center.add(listCard, BorderLayout.CENTER);

            page.add(center, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            results.add(Ui.emptyState("◷", "准备就绪", "选择教学楼与节次后点击「查询空教室」或「刷新」", null));
            revalidate();
            repaint();
        }

        private void loadBuildings() {
            Ui.async(() -> new ClassroomClient(new HttpSession()).fetchBuildings(),
                    json -> {
                        List<ClassroomParser.Building> parsed = ClassroomParser.parseBuildings(json);
                        if (parsed == null || parsed.isEmpty()) {
                            return;
                        }
                        buildings = parsed;
                        List<String> ids = new ArrayList<>();
                        buildingCombo.removeAllItems();
                        for (ClassroomParser.Building building : buildings) {
                            buildingCombo.addItem(building.name);
                            ids.add(building.id);
                        }
                        buildingIds = ids.toArray(new String[0]);
                    },
                    error -> {
                        // 接口不可用时保留内置 A/B/C/D 座兜底，不清空界面
                    });
        }

        private void query() {
            if (buildingIds.length == 0) {
                applyFallbackBuildings();
            }
            int index = Math.max(0, Math.min(buildingIds.length - 1, buildingCombo.getSelectedIndex()));
            String id = buildingIds[index];
            results.removeAll();
            results.add(Ui.loadingState("正在查询今日教室占用…"));
            results.revalidate();
            results.repaint();
            Ui.async(() -> new ClassroomClient(new HttpSession()).fetchBuildingDay(id),
                    json -> {
                        schedule = ClassroomParser.parseDay(json);
                        render();
                    },
                    error -> {
                        results.removeAll();
                        results.add(Ui.errorState("查询失败：" + Ui.describe(error)
                                + "（请确认网络可访问校内教室系统）", null));
                        results.revalidate();
                        results.repaint();
                    });
        }

        private void render() {
            results.removeAll();
            if (schedule == null || schedule.rooms.isEmpty()) {
                summaryLabel.setText("暂无教室数据");
                results.add(Ui.emptyState("◷", "没有获取到教室数据", "请换一栋教学楼或点击「刷新」重试", null));
            } else {
                summaryLabel.setText("共 " + schedule.totalCount + " 间 · 此刻实时空闲 "
                        + schedule.currentFreeCount + " 间 · 全天无课 " + schedule.freeCount + " 间");
                String keyword = keywordField.getText() == null ? "" : keywordField.getText().trim();
                int periodIdx = periodCombo.getSelectedIndex(); // 0=全部节次, 1=全天无课, 2..13=第1..12节
                int free = 0;
                for (ClassroomParser.RoomSlot room : schedule.rooms) {
                    if (!keyword.isEmpty() && !room.name.toLowerCase(java.util.Locale.ROOT)
                            .contains(keyword.toLowerCase(java.util.Locale.ROOT))) {
                        continue;
                    }
                    if (periodIdx == 1) {
                        if (!room.allDayFree()) {
                            continue;
                        }
                    } else if (periodIdx >= 2) {
                        int targetPeriod = periodIdx - 1;
                        if (!room.isFreeAt(targetPeriod)) {
                            continue;
                        }
                    }
                    boolean anyFree = false;
                    StringBuilder freeInfo = new StringBuilder();
                    int maxP = Math.min(schedule.maxPeriod, room.occupied.length - 1);
                    for (int p = 1; p <= maxP; p++) {
                        if (!room.occupied[p]) {
                            anyFree = true;
                            if (freeInfo.length() > 0) {
                                freeInfo.append(", ");
                            }
                            freeInfo.append(p);
                        }
                    }
                    if (!anyFree) {
                        continue;
                    }
                    free++;
                    results.add(roomRow(room, freeInfo.toString()));
                    results.add(javax.swing.Box.createVerticalStrut(6));
                }
                if (free == 0) {
                    results.add(Ui.emptyState("◷", "没有匹配的空闲教室", "换个节次或关键词试试", null));
                }
            }
            results.revalidate();
            results.repaint();
        }

        private JComponent roomRow(ClassroomParser.RoomSlot room, String freePeriods) {
            Ui.RoundPanel row = new Ui.RoundPanel(10);
            row.setFill(Theme.SURFACE);
            row.setShadow(false);
            row.setStroke(Theme.BORDER);
            row.setLayout(new BorderLayout(12, 0));
            row.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));

            JPanel left = new JPanel();
            left.setOpaque(false);
            left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel name = new javax.swing.JLabel(room.name);
            name.setFont(Ui.font(13, true));
            name.setForeground(Theme.TEXT);
            StringBuilder meta = new StringBuilder("空闲节次：第 ").append(freePeriods).append(" 节");
            if (room.seats > 0) {
                meta.append(" · ").append(room.seats).append(" 座");
            }
            left.add(name);
            left.add(javax.swing.Box.createVerticalStrut(2));
            left.add(Ui.hint(meta.toString()));
            row.add(left, BorderLayout.CENTER);
            row.add(Ui.badge(room.allDayFree() ? "全天无课" : "有空节",
                    room.allDayFree() ? "success" : "brand"), BorderLayout.EAST);
            return row;
        }
    }

    // ==================================================================
    // 邮箱
    // ==================================================================

    static final class MailPage extends JPanel {
        private final DesktopPrefs prefs;
        private final JPanel messageList = new JPanel();
        private final javax.swing.JEditorPane detail = new javax.swing.JEditorPane("text/html", "");
        private final JPanel folderList = new JPanel();
        private final javax.swing.JLabel statusLabel = Ui.hint("尚未登录");
        private List<MailParser.Message> messages = new ArrayList<>();
        private int currentFolder = 1;

        MailPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
            if (prefs.getSecret("mail.cookie") != null && !prefs.getSecret("mail.cookie").isEmpty()) {
                refresh();
            }
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.FlatButton refresh = Ui.iconTextButton(Ui.Icon.REFRESH, "刷新", true);
            refresh.addActionListener(event -> refresh());
            Ui.FlatButton browser = Ui.secondary("浏览器登录并获取");
            browser.addActionListener(event -> grabCookie());
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.setOpaque(false);
            actions.add(statusLabel);
            actions.add(browser);
            actions.add(refresh);
            page.add(Ui.header("校园邮箱", "收件箱 · 邮件列表 · 正文（Coremail）", actions), BorderLayout.NORTH);

            JPanel columns = new JPanel(new BorderLayout(0, Ui.GAP));
            columns.setOpaque(false);

            // 左：文件夹
            Ui.RoundPanel folders = Ui.card();
            folders.setPreferredSize(new Dimension(180, 0));
            folders.add(Ui.title("文件夹"), BorderLayout.NORTH);
            folderList.setOpaque(false);
            folderList.setLayout(new javax.swing.BoxLayout(folderList, javax.swing.BoxLayout.Y_AXIS));
            folders.add(folderList, BorderLayout.CENTER);
            columns.add(folders, BorderLayout.WEST);

            // 中：列表
            Ui.RoundPanel listCard = Ui.card();
            listCard.add(Ui.title("邮件列表"), BorderLayout.NORTH);
            messageList.setOpaque(false);
            messageList.setLayout(new javax.swing.BoxLayout(messageList, javax.swing.BoxLayout.Y_AXIS));
            listCard.add(Ui.listScroll(messageList), BorderLayout.CENTER);
            messageList.add(Ui.emptyState("✉", "尚未加载", "点击右上角刷新或先登录", null));

            // 右：详情
            Ui.RoundPanel detailCard = Ui.card();
            detailCard.add(Ui.title("邮件详情"), BorderLayout.NORTH);
            detail.setEditable(false);
            detail.setForeground(Theme.TEXT);
            detail.setBackground(Theme.SURFACE);
            detail.setBorder(BorderFactory.createEmptyBorder(8, 4, 8, 4));
            detailCard.add(Ui.scroll(detail), BorderLayout.CENTER);

            JPanel middle = new JPanel(new GridLayout(1, 1));
            middle.setOpaque(false);
            middle.add(listCard);
            columns.add(middle, BorderLayout.CENTER);
            columns.add(detailCard, BorderLayout.EAST);
            detailCard.setPreferredSize(new Dimension(360, 0));

            page.add(columns, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            renderFolders();
            revalidate();
            repaint();
        }

        private void renderFolders() {
            folderList.removeAll();
            String[][] folders = {{"收件箱", "1"}, {"未读", "1"}, {"已读", "1"}};
            for (String[] folder : folders) {
                Ui.FlatButton button = Ui.textButton(folder[0]);
                button.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
                button.addActionListener(event -> {
                    currentFolder = Integer.parseInt(folder[1]);
                    refresh();
                });
                folderList.add(button);
                folderList.add(javax.swing.Box.createVerticalStrut(4));
            }
            folderList.revalidate();
            folderList.repaint();
        }

        private void refresh() {
            String cookie = prefs.getSecret("mail.cookie");
            if (cookie == null || cookie.isEmpty()) {
                statusLabel.setText("未登录：请点「浏览器登录并获取」");
                return;
            }
            statusLabel.setText("加载中…");
            messageList.removeAll();
            messageList.add(Ui.loadingState("正在加载邮件…"));
            messageList.revalidate();
            final int folder = currentFolder;
            Ui.async(() -> {
                HttpSession session = new HttpSession();
                MailClient client = new MailClient(session, cookie);
                String foldersJson = client.fetchFolders();
                String listJson = client.fetchMessages(1, 0, 30);
                return new String[]{foldersJson, listJson};
            }, result -> {
                if (!MailParser.isOk(result[0]) || !MailParser.isOk(result[1])) {
                    String code = MailParser.errorCode(result[0]);
                    statusLabel.setText(code);
                    messageList.removeAll();
                    messageList.add(Ui.errorState(code, null));
                    messageList.revalidate();
                    return;
                }
                messages = MailParser.parseMessages(result[1]);
                int unread = 0;
                for (MailParser.Folder f : MailParser.parseFolders(result[0])) {
                    if ("收件箱".equals(f.name)) {
                        unread = f.unreadCount;
                    }
                }
                statusLabel.setText("共 " + messages.size() + " 封 · 未读 " + unread);
                renderMessages(folder);
            }, error -> {
                statusLabel.setText("加载失败");
                messageList.removeAll();
                messageList.add(Ui.errorState(Ui.describe(error), null));
                messageList.revalidate();
            });
        }

        private void renderMessages(int folder) {
            messageList.removeAll();
            int count = 0;
            for (MailParser.Message message : messages) {
                if (folder == 1 && message.read) {
                    continue;
                }
                messageList.add(messageRow(message));
                messageList.add(javax.swing.Box.createVerticalStrut(4));
                count++;
            }
            if (count == 0) {
                messageList.add(Ui.emptyState("✉", "没有邮件", "当前分类为空", null));
            }
            messageList.revalidate();
            messageList.repaint();
        }

        private JComponent messageRow(MailParser.Message message) {
            Ui.RoundPanel row = new Ui.RoundPanel(8);
            row.setFill(message.read ? Theme.SURFACE : Theme.brandSoft());
            row.setShadow(false);
            row.setStroke(Theme.BORDER);
            row.setLayout(new BorderLayout(8, 0));
            row.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            row.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            javax.swing.JLabel subject = new javax.swing.JLabel(message.subject);
            subject.setFont(Ui.font(12, !message.read));
            subject.setForeground(Theme.TEXT);
            row.add(subject, BorderLayout.CENTER);
            JPanel right = new JPanel();
            right.setOpaque(false);
            right.setLayout(new javax.swing.BoxLayout(right, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel from = Ui.hint(message.shortFrom());
            javax.swing.JLabel date = Ui.hint(message.date);
            right.add(from);
            right.add(date);
            row.add(right, BorderLayout.EAST);
            row.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent event) {
                    openMessage(message);
                }
            });
            return row;
        }

        private void openMessage(MailParser.Message message) {
            detail.setText("<html><body style='font-family:Microsoft YaHei UI;color:#333'>"
                    + "<p style='color:#666'>加载中…</p></body></html>");
            String cookie = prefs.getSecret("mail.cookie");
            Ui.async(() -> new MailClient(new HttpSession(), cookie).fetchMessage(message.id),
                    json -> {
                        if (!MailParser.isOk(json)) {
                            detail.setText("<html><body><p>读取失败：" + MailParser.errorCode(json)
                                    + "</p></body></html>");
                            return;
                        }
                        MailParser.Body body = MailParser.parseBody(json);
                        if (body == null) {
                            detail.setText("<html><body><p>没有正文内容</p></body></html>");
                            return;
                        }
                        String content = body.html ? body.content
                                : "<pre>" + escape(body.content) + "</pre>";
                        detail.setText("<html><body style='font-family:Microsoft YaHei UI;"
                                + "font-size:12px;color:#333'>"
                                + "<div style='color:#666;font-size:11px'>发件人：" + escape(body.from)
                                + "<br/>时间：" + escape(body.date) + "</div><hr/>" + content
                                + "</body></html>");
                        detail.setCaretPosition(0);
                    },
                    error -> detail.setText("<html><body><p>读取失败：" + escape(Ui.describe(error))
                            + "</p></body></html>"));
        }

        private void grabCookie() {
            String browser = BrowserCookieGrabber.findBrowser();
            if (browser.isEmpty()) {
                Ui.toast(this, "未找到 Edge 或 Chrome", "error");
                return;
            }
            final javax.swing.JDialog progress = new javax.swing.JDialog(
                    (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(this),
                    "等待校园邮箱登录", true);
            JPanel content = new JPanel(new BorderLayout(0, 10));
            content.setBackground(Theme.BG);
            content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
            content.add(new JLabel("<html>已在浏览器打开校园邮箱登录页（支持信息门户登录），"
                    + "进入收件箱后将自动读取完整会话 Cookie（最多等 3 分钟）…</html>"),
                    BorderLayout.CENTER);
            final boolean[] cancelled = {false};
            Ui.FlatButton cancel = Ui.secondary("取消");
            cancel.addActionListener(e -> {
                cancelled[0] = true;
                progress.dispose();
            });
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            footer.setOpaque(false);
            footer.add(cancel);
            content.add(footer, BorderLayout.SOUTH);
            progress.setContentPane(content);
            progress.setSize(470, 180);
            progress.setLocationRelativeTo(this);

            final Process[] proc = new Process[1];
            try {
                proc[0] = BrowserCookieGrabber.openLoginWindow(
                        browser, "https://mail.csu.edu.cn/");
            } catch (Exception error) {
                Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
                return;
            }

            statusLabel.setText("等待浏览器登录…");
            Thread worker = new Thread(() -> {
                // 先等到 Coremail.sid 出现，再取 mail.csu.edu.cn 整包 Cookie（必须同时包含 Coremail 与 Coremail.sid）
                String sid = BrowserCookieGrabber.waitForCookie(
                        "mail.csu.edu.cn", "Coremail.sid", 180_000L, () -> cancelled[0]);
                String fullJar = "";
                if (sid != null && !sid.isEmpty() && !cancelled[0]) {
                    fullJar = BrowserCookieGrabber.waitForCookieJar(
                            "mail.csu.edu.cn", 5_000L, () -> cancelled[0]);
                    if (fullJar == null || !fullJar.contains("Coremail.sid=")) {
                        fullJar = (fullJar == null || fullJar.isEmpty() ? "" : fullJar + "; ")
                                + "Coremail.sid=" + sid;
                    }
                }
                final String finalCookie = fullJar;
                javax.swing.SwingUtilities.invokeLater(() -> {
                    progress.dispose();
                    if (proc[0] != null && proc[0].isAlive()) {
                        try {
                            proc[0].destroy();
                        } catch (Exception ignored) {
                        }
                    }
                    if (cancelled[0]) {
                        statusLabel.setText("已取消登录");
                        return;
                    }
                    if (finalCookie == null || finalCookie.isEmpty()) {
                        statusLabel.setText("未读到会话，可重试");
                        Ui.toast(this, "等待超时：请确认浏览器里已进入收件箱", "warning");
                        return;
                    }
                    prefs.setSecret("mail.cookie", finalCookie);
                    statusLabel.setText("已获取完整会话");
                    Ui.toast(this, "校园邮箱登录成功，正在刷新收件箱…", "success");
                    refresh();
                });
            }, "zn-mail-browser");
            worker.setDaemon(true);
            worker.start();
            progress.setVisible(true);
        }

        private static String escape(String text) {
            return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;")
                    .replace(">", "&gt;");
        }
    }

    // ==================================================================
    // 图书借阅
    // ==================================================================

    static final class LibraryPage extends JPanel {
        private final DesktopPrefs prefs;
        private final JPanel list = new JPanel();
        private final javax.swing.JLabel statLoans = new javax.swing.JLabel("—");
        private final javax.swing.JLabel statSoon = new javax.swing.JLabel("—");
        private final javax.swing.JLabel statOverdue = new javax.swing.JLabel("—");

        LibraryPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
            if (prefs.getSecret("library.auth") != null
                    && !prefs.getSecret("library.auth").isEmpty()) {
                load();
            }
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.FlatButton refresh = Ui.iconTextButton(Ui.Icon.REFRESH, "刷新借阅", true);
            refresh.addActionListener(event -> load());
            Ui.FlatButton webLogin = Ui.secondary("浏览器登录");
            webLogin.addActionListener(event -> browserLogin());
            Ui.FlatButton bind = Ui.secondary("粘贴令牌");
            bind.addActionListener(event -> bindDialog());
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            actions.setOpaque(false);
            actions.add(webLogin);
            actions.add(bind);
            actions.add(refresh);
            page.add(Ui.header("图书借阅", "在借图书 · 到期提醒（图书馆 OPAC）", actions), BorderLayout.NORTH);

            JPanel stats = new JPanel(new GridLayout(1, 3, Ui.GAP, 0));
            stats.setOpaque(false);
            stats.add(statCard("当前借阅", statLoans, Theme.BRAND));
            stats.add(statCard("即将到期", statSoon, Theme.WARN));
            stats.add(statCard("已逾期", statOverdue, Theme.ERR));

            list.setOpaque(false);
            list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
            Ui.RoundPanel listCard = Ui.card();
            listCard.add(Ui.title("借阅记录"), BorderLayout.NORTH);
            listCard.add(Ui.listScroll(list), BorderLayout.CENTER);
            list.add(Ui.emptyState("▤", "尚未同步", "绑定借阅账号后点击刷新", null));

            JPanel body = new JPanel(new BorderLayout(0, Ui.GAP));
            body.setOpaque(false);
            body.add(stats, BorderLayout.NORTH);
            body.add(listCard, BorderLayout.CENTER);
            page.add(body, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        private Ui.RoundPanel statCard(String title, javax.swing.JLabel value, Color accent) {
            Ui.RoundPanel card = Ui.card();
            card.add(Ui.subtitle(title), BorderLayout.NORTH);
            value.setFont(Ui.display(28));
            value.setForeground(accent);
            card.add(value, BorderLayout.CENTER);
            return card;
        }

        private void browserLogin() {
            String browser = BrowserCookieGrabber.findBrowser();
            if (browser.isEmpty()) {
                Ui.toast(this, "未找到 Edge 或 Chrome，可点「粘贴令牌」手动绑定", "warning");
                return;
            }
            final javax.swing.JDialog progress = new javax.swing.JDialog(
                    (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(this),
                    "等待图书馆网页登录", true);
            JPanel content = new JPanel(new BorderLayout(0, 10));
            content.setBackground(Theme.BG);
            content.setBorder(BorderFactory.createEmptyBorder(16, 18, 12, 18));
            content.add(new JLabel("<html>已在浏览器打开图书馆登录页（opac.lib.csu.edu.cn），"
                    + "请完成登录后等待自动读取借阅会话（最多 3 分钟）…</html>"), BorderLayout.CENTER);
            final boolean[] cancelled = {false};
            Ui.FlatButton cancel = Ui.secondary("取消");
            cancel.addActionListener(e -> {
                cancelled[0] = true;
                progress.dispose();
            });
            JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
            footer.setOpaque(false);
            footer.add(cancel);
            content.add(footer, BorderLayout.SOUTH);
            progress.setContentPane(content);
            progress.setSize(460, 180);
            progress.setLocationRelativeTo(this);

            final Process[] proc = new Process[1];
            try {
                proc[0] = BrowserCookieGrabber.openLoginWindow(
                        browser, "https://opac.lib.csu.edu.cn/login");
            } catch (Exception error) {
                Ui.toast(this, "打开浏览器失败：" + Ui.describe(error), "error");
                return;
            }

            Thread worker = new Thread(() -> {
                String jwt = BrowserCookieGrabber.waitForCookie(
                        "opac.lib.csu.edu.cn", "jwt", 180_000L, () -> cancelled[0]);
                javax.swing.SwingUtilities.invokeLater(() -> {
                    progress.dispose();
                    if (proc[0] != null && proc[0].isAlive()) {
                        try {
                            proc[0].destroy();
                        } catch (Exception ignored) {
                        }
                    }
                    if (cancelled[0]) {
                        return;
                    }
                    if (jwt == null || jwt.isEmpty()) {
                        Ui.toast(this, "等待超时，未读取到图书馆 jwt 会话", "warning");
                        return;
                    }
                    String group = LibraryParser.groupFromJwt(jwt);
                    if (group == null || group.isEmpty()) {
                        group = "200105";
                    }
                    prefs.setSecret("library.auth", "jwtOpacAuth: " + jwt + "\ngroupCode: " + group);
                    Ui.toast(this, "图书馆登录成功，正在刷新借阅记录…", "success");
                    load();
                });
            }, "zn-lib-browser");
            worker.setDaemon(true);
            worker.start();
            progress.setVisible(true);
        }

        private void bindDialog() {
            Ui.TextInput input = Ui.input("借阅系统登录串（JWT / 浏览器复制）", 360);
            int result = javax.swing.JOptionPane.showConfirmDialog(this, input, "绑定借阅账号",
                    javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE);
            if (result != javax.swing.JOptionPane.OK_OPTION) {
                return;
            }
            LibraryParser.Auth auth = LibraryParser.parseAuth(input.getText());
            if (auth == null || !auth.valid()) {
                Ui.toast(this, "登录串格式不正确（需包含 jwtOpacAuth 或裸 JWT）", "warning");
                return;
            }
            prefs.setSecret("library.auth", "jwtOpacAuth: " + auth.jwt + "\ngroupCode: " + auth.groupCode);
            load();
        }

        private void load() {
            String raw = prefs.getSecret("library.auth");
            LibraryParser.Auth auth = LibraryParser.parseAuth(raw);
            if (auth == null || !auth.valid()) {
                Ui.toast(this, "请先通过「浏览器登录」或「粘贴令牌」绑定借阅账号", "warning");
                return;
            }
            list.removeAll();
            list.add(Ui.loadingState("正在同步借阅记录…"));
            list.revalidate();
            Ui.async(() -> {
                LibraryClient client = new LibraryClient(new HttpSession(), auth.jwt, auth.groupCode);
                String userJson = client.fetchUserInfo();
                String loansJson = client.fetchLoans(1, 30);
                return new String[]{userJson, loansJson};
            }, result -> {
                LibraryParser.Result parsed = LibraryParser.parseLoans(result[1]);
                if (!parsed.ok) {
                    list.removeAll();
                    list.add(Ui.errorState(parsed.message, null));
                    list.revalidate();
                    return;
                }
                renderLoans(parsed);
            }, error -> {
                list.removeAll();
                list.add(Ui.errorState("同步失败：" + Ui.describe(error), null));
                list.revalidate();
            });
        }

        private void renderLoans(LibraryParser.Result result) {
            list.removeAll();
            int soon = 0;
            int overdue = 0;
            for (LibraryParser.Loan loan : result.loans) {
                Integer d = loan.daysLeft();
                long days = d == null ? 999L : d.longValue();
                if (days < 0) {
                    overdue++;
                } else if (days <= 3) {
                    soon++;
                }
                list.add(loanRow(loan));
                list.add(javax.swing.Box.createVerticalStrut(6));
            }
            statLoans.setText(String.valueOf(result.loans.size()));
            statSoon.setText(String.valueOf(soon));
            statOverdue.setText(String.valueOf(overdue));
            if (result.loans.isEmpty()) {
                list.add(Ui.emptyState("▤", "没有在借图书", "全部归还啦", null));
            }
            list.revalidate();
            list.repaint();
        }

        private JComponent loanRow(LibraryParser.Loan loan) {
            Integer d = loan.daysLeft();
            long days = d == null ? 999L : d.longValue();
            String type = d == null ? "neutral" : (days < 0 ? "error" : days <= 3 ? "warning" : "success");
            String label = d == null ? "应还 " + loan.dueDate
                    : (days < 0 ? "已逾期 " + (-days) + " 天"
                    : days == 0 ? "今天到期" : "剩 " + days + " 天");
            Ui.RoundPanel row = new Ui.RoundPanel(10);
            row.setFill(Theme.SURFACE);
            row.setShadow(false);
            row.setStroke(Theme.BORDER);
            row.setLayout(new BorderLayout(10, 0));
            row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));

            JPanel info = new JPanel();
            info.setOpaque(false);
            info.setLayout(new javax.swing.BoxLayout(info, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel title = new javax.swing.JLabel(loan.title);
            title.setFont(Ui.font(13, true));
            title.setForeground(Theme.TEXT);
            javax.swing.JLabel sub = Ui.hint((loan.author.isEmpty() ? "" : loan.author + " · ")
                    + "应还 " + loan.dueDate);
            info.add(title);
            info.add(javax.swing.Box.createVerticalStrut(3));
            info.add(sub);
            row.add(info, BorderLayout.CENTER);
            row.add(Ui.badge(label, type), BorderLayout.EAST);
            return row;
        }
    }

    // ------------------------------------------------------------------
    // 共用
    // ------------------------------------------------------------------

    static String[] resolveAccount(DesktopPrefs prefs) {
        for (String account : prefs.accounts()) {
            if (!prefs.enabled(account)) {
                continue;
            }
            String password = prefs.password(account);
            if (password != null && !password.isEmpty()) {
                return new String[]{account, password};
            }
        }
        for (String account : prefs.accounts()) {
            String password = prefs.password(account);
            if (password != null && !password.isEmpty()) {
                return new String[]{account, password};
            }
        }
        return null;
    }
}
