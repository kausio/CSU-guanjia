package com.csu.dk.desktop;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;

/** 作业、校园服务、设置页面。 */
final class MiscPages {

    private MiscPages() {
    }

    // ==================================================================
    // 作业管理
    // ==================================================================

    static final class HomeworkPage extends JPanel {
        private final DesktopPrefs prefs;
        private final HomeworkStore store;
        private final JPanel list = new JPanel();
        private String filter = "pending";

        HomeworkPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            this.store = new HomeworkStore(prefs);
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.FlatButton add = Ui.iconTextButton(Ui.Icon.PLUS, "新增作业", true);
            add.addActionListener(event -> editDialog(null));
            Ui.FlatButton syncLms = Ui.iconTextButton(Ui.Icon.REFRESH, "同步畅课", false);
            syncLms.addActionListener(event -> syncFromLms());
            JPanel headRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 8, 0));
            headRow.setOpaque(false);
            headRow.add(add);
            headRow.add(syncLms);
            page.add(Ui.header("作业管理", "本地作业 + 畅课自动同步 · 截止提醒", headRow), BorderLayout.NORTH);

            JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            tabs.setOpaque(false);
            String[][] options = {{"pending", "待完成"}, {"soon", "即将截止"}, {"done", "已完成"}, {"all", "全部"}};
            for (String[] option : options) {
                boolean active = option[0].equals(filter);
                Ui.FlatButton button = active ? Ui.primary(option[1]) : Ui.secondary(option[1]);
                button.addActionListener(event -> {
                    filter = option[0];
                    build();
                });
                tabs.add(button);
            }

            list.setOpaque(false);
            list.setLayout(new javax.swing.BoxLayout(list, javax.swing.BoxLayout.Y_AXIS));
            Ui.RoundPanel card = Ui.card();
            card.add(tabs, BorderLayout.NORTH);
            card.add(Ui.listScroll(list), BorderLayout.CENTER);

            page.add(card, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            render();
            revalidate();
            repaint();
        }

        private void render() {
            list.removeAll();
            List<HomeworkStore.Item> items = store.all();
            // 畅课待办（一键登录自动同步）
            java.util.List<com.csu.dk.lms.LmsParser.Todo> lmsTodos =
                    new LmsTodoStore(prefs).todos();
            int lmsShown = 0;
            long lmsNow = System.currentTimeMillis();
            for (com.csu.dk.lms.LmsParser.Todo todo : lmsTodos) {
                if (todo.endTimeMillis > 0 && todo.endTimeMillis < lmsNow) {
                    continue;
                }
                if ("done".equals(filter)) {
                    continue;
                }
                list.add(lmsRow(todo));
                list.add(Box.createVerticalStrut(6));
                lmsShown++;
            }
            int shown = 0;
            for (HomeworkStore.Item item : items) {
                if ("pending".equals(filter) && item.done()) {
                    continue;
                }
                if ("done".equals(filter) && !item.done()) {
                    continue;
                }
                if ("soon".equals(filter)) {
                    long days = item.daysLeft();
                    if (item.done() || days > 3) {
                        continue;
                    }
                }
                list.add(row(item));
                list.add(Box.createVerticalStrut(6));
                shown++;
            }
            if (shown == 0 && lmsShown == 0) {
                list.add(Ui.emptyState("✓", "没有作业", "点击右上角「新增作业」记录一条", null));
            }
            list.revalidate();
            list.repaint();
        }


        /** 畅课待办行（只读，来自一键登录同步）。 */
        private JComponent lmsRow(com.csu.dk.lms.LmsParser.Todo todo) {
            Ui.RoundPanel row = new Ui.RoundPanel(8);
            row.setFill(Theme.SURFACE);
            row.setShadow(false);
            row.setStroke(Theme.BORDER);
            row.setLayout(new BorderLayout(8, 0));
            row.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            JPanel left = new JPanel();
            left.setOpaque(false);
            left.setLayout(new javax.swing.BoxLayout(left, javax.swing.BoxLayout.Y_AXIS));
            JPanel titleRow = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 6, 0));
            titleRow.setOpaque(false);
            titleRow.add(Ui.badge("畅课", "brand"));
            javax.swing.JLabel title = new javax.swing.JLabel(todo.title);
            title.setFont(Ui.font(13, false));
            title.setForeground(Theme.TEXT);
            titleRow.add(title);
            left.add(titleRow);
            if (!todo.courseName.isEmpty()) {
                left.add(Ui.hint(todo.courseName));
            }
            row.add(left, BorderLayout.CENTER);
            String due = todo.endTimeMillis > 0
                    ? com.csu.dk.lms.LmsParser.formatDeadline(todo.endTimeMillis) : "无截止";
            row.add(Ui.hint(due), BorderLayout.EAST);
            return row;
        }

        /** 用已保存账号同步畅课作业（一键登录也会自动做）。 */
        /** 同步畅课作业：先试静默登录，失败则引导用浏览器登录抓会话。 */
        private void syncFromLms() {
            String[] account = LoginCenter.resolveAccount(prefs);
            if (account == null) {
                Ui.toast(this, "请先在打卡页添加账号并保存密码", "warning");
                return;
            }
            Ui.toast(this, "正在同步畅课作业…", "info");
            new Thread(() -> {
                LmsTodoStore.SyncResult result =
                        new LmsTodoStore(prefs).sync(account[0], account[1]);
                javax.swing.SwingUtilities.invokeLater(() -> {
                    if (result.ok) {
                        Ui.toast(this, result.message, "success");
                        build();
                    } else {
                        offerBrowserLogin(result.message);
                    }
                });
            }, "lms-sync").start();
        }

        /** 静默登录失败时：问一次要不要打开浏览器登录。 */
        private void offerBrowserLogin(String reason) {
            int answer = javax.swing.JOptionPane.showConfirmDialog(this,
                    "畅课自动登录失败：" + reason
                            + "\n\n是否打开浏览器登录一次？"
                            + "（登录后会自动读回会话，以后就能一键同步）",
                    "同步畅课作业",
                    javax.swing.JOptionPane.YES_NO_OPTION,
                    javax.swing.JOptionPane.QUESTION_MESSAGE);
            if (answer != javax.swing.JOptionPane.YES_OPTION) {
                return;
            }
            javax.swing.JDialog progress = new javax.swing.JDialog();
            progress.setTitle("等待畅课登录");
            progress.setModal(false);
            progress.setSize(360, 110);
            progress.setLocationRelativeTo(this);
            progress.add(new javax.swing.JLabel(
                    "已在浏览器打开畅课登录页，请完成登录（最多等 3 分钟）…",
                    javax.swing.SwingConstants.CENTER));
            progress.setVisible(true);
            new Thread(() -> {
                LmsBrowserLogin.loginInBrowser(prefs, (cookie, error) ->
                        javax.swing.SwingUtilities.invokeLater(() -> {
                            progress.dispose();
                            if (cookie == null || cookie.isEmpty()) {
                                Ui.toast(this, "登录未完成：" + error, "error");
                                return;
                            }
                            new Thread(() -> {
                                LmsTodoStore.SyncResult syncResult =
                                        new LmsTodoStore(prefs).fetchWithCookie(cookie);
                                javax.swing.SwingUtilities.invokeLater(() -> {
                                    if (syncResult.ok) {
                                        Ui.toast(this, syncResult.message, "success");
                                    } else {
                                        Ui.toast(this, "同步失败："
                                                + syncResult.message, "error");
                                    }
                                    build();
                                });
                            }, "lms-sync2").start();
                        }));
            }, "lms-browser").start();
        }

        private JComponent row(HomeworkStore.Item item) {
            Ui.RoundPanel row = new Ui.RoundPanel(10);
            row.setFill(item.done() ? Theme.HOVER : Theme.SURFACE);
            row.setShadow(false);
            row.setStroke(Theme.BORDER);
            row.setLayout(new BorderLayout(10, 0));
            row.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 66));

            javax.swing.JCheckBox done = new javax.swing.JCheckBox();
            done.setOpaque(false);
            done.setSelected(item.done());
            done.addActionListener(event -> {
                store.setStatus(item.id, done.isSelected() ? "done" : "todo");
                render();
            });
            row.add(done, BorderLayout.WEST);

            JPanel info = new JPanel();
            info.setOpaque(false);
            info.setLayout(new javax.swing.BoxLayout(info, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel title = new javax.swing.JLabel(item.title);
            title.setFont(Ui.font(13, true));
            title.setForeground(item.done() ? Theme.TEXT3 : Theme.TEXT);
            javax.swing.JLabel sub = Ui.hint((item.course.isEmpty() ? "未关联课程" : item.course)
                    + " · 截止 " + HomeworkStore.formatFull(item.dueMillis)
                    + (item.note.isEmpty() ? "" : " · " + item.note));
            info.add(title);
            info.add(Box.createVerticalStrut(3));
            info.add(sub);
            row.add(info, BorderLayout.CENTER);

            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            actions.setOpaque(false);
            long days = item.daysLeft();
            if (!item.done()) {
                String type = days < 0 ? "error" : days <= 3 ? "warning" : "neutral";
                String text = days < 0 ? "已逾期" : days == 0 ? "今天" : days + " 天";
                actions.add(Ui.badge(text, type));
            }
            if ("high".equals(item.priority)) {
                actions.add(Ui.badge("高优先", "error"));
            }
            Ui.FlatButton edit = Ui.textButton("编辑");
            edit.addActionListener(event -> editDialog(item));
            Ui.FlatButton delete = Ui.textButton("删除");
            delete.addActionListener(event -> {
                store.remove(item.id);
                render();
                Ui.toast(this, "已删除", "success");
            });
            actions.add(edit);
            actions.add(delete);
            row.add(actions, BorderLayout.EAST);
            return row;
        }

        private void editDialog(HomeworkStore.Item existing) {
            HomeworkStore.Item item = existing == null ? new HomeworkStore.Item() : existing.copy();
            if (existing == null) {
                item.id = HomeworkStore.newId();
            }
            Ui.TextInput title = Ui.input("作业名称");
            title.setText(item.title);
            javax.swing.JComboBox<String> course = Ui.combo(courseNames());
            if (!item.course.isEmpty()) {
                course.setSelectedItem(item.course);
            }
            javax.swing.JComboBox<String> priority = Ui.combo(new String[]{"normal:普通", "high:高", "low:低"});
            Ui.TextInput due = Ui.input("截止日期 yyyy-MM-dd", 160);
            if (item.dueMillis > 0) {
                due.setText(new java.text.SimpleDateFormat("yyyy-MM-dd").format(
                        new java.util.Date(item.dueMillis)));
            }
            Ui.TextInput note = Ui.input("备注");
            note.setText(item.note);

            JPanel form = new JPanel(new GridLayout(5, 2, 10, 10));
            form.setOpaque(false);
            form.add(Ui.subtitle("作业名称"));
            form.add(title);
            form.add(Ui.subtitle("所属课程"));
            form.add(course);
            form.add(Ui.subtitle("优先级"));
            form.add(priority);
            form.add(Ui.subtitle("截止日期"));
            form.add(due);
            form.add(Ui.subtitle("备注"));
            form.add(note);

            int result = javax.swing.JOptionPane.showConfirmDialog(this, form,
                    existing == null ? "新增作业" : "编辑作业",
                    javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE);
            if (result != javax.swing.JOptionPane.OK_OPTION) {
                return;
            }
            if (title.getText().trim().isEmpty()) {
                Ui.toast(this, "请填写作业名称", "warning");
                return;
            }
            item.title = title.getText().trim();
            item.course = String.valueOf(course.getSelectedItem() == null ? "" : course.getSelectedItem());
            String priorityText = String.valueOf(priority.getSelectedItem());
            item.priority = priorityText.contains(":") ? priorityText.substring(0, priorityText.indexOf(':')) : "normal";
            item.note = note.getText().trim();
            item.dueMillis = parseDate(due.getText().trim());
            store.upsert(item);
            render();
            Ui.toast(this, existing == null ? "已新增作业" : "已保存", "success");
        }

        private String[] courseNames() {
            List<String> names = new ArrayList<>();
            names.add("");
            String raw = prefs.timetable();
            try {
                org.json.JSONArray array = new org.json.JSONArray(raw == null ? "[]" : raw);
                for (int i = 0; i < array.length(); i++) {
                    org.json.JSONObject json = array.optJSONObject(i);
                    String name = json == null ? "" : json.optString("name", "");
                    if (!name.isEmpty() && !names.contains(name)) {
                        names.add(name);
                    }
                }
            } catch (Exception ignored) {
            }
            return names.toArray(new String[0]);
        }

        private long parseDate(String text) {
            if (text == null || text.isEmpty()) {
                return 0L;
            }
            try {
                return new java.text.SimpleDateFormat("yyyy-MM-dd").parse(text).getTime();
            } catch (Exception error) {
                return 0L;
            }
        }
    }

    // ==================================================================
    // 校园服务
    // ==================================================================

    static final class ServicesPage extends JPanel {
        /** 服务条目（真实地址，来自项目既有配置）。 */
        private static final Object[][] SERVICES = {
                {"教务系统", "成绩、选课、课表查询", "https://csujwc.its.csu.edu.cn/", "教务服务"},
                {"统一身份认证", "账号密码与安全设置", "https://ca.csu.edu.cn/authserver/login", "教务服务"},
                {"信息门户", "一站式门户与子系统入口", "https://my.csu.edu.cn/newcsuxszd/index.html#/", "教务服务"},
                {"办事大厅", "证明办理、审批服务", "https://ehall.csu.edu.cn/", "行政服务"},
                {"学工系统", "综测、评奖、资助", "https://zhxg.csu.edu.cn/znzhxgpt_web", "行政服务"},
                {"校园卡", "余额与消费查询", "https://ecard.csu.edu.cn/", "校园生活"},
                {"校园邮箱", "收发邮件", "https://mail.csu.edu.cn/", "校园生活"},
                {"畅课平台", "课程资料与作业", "https://lms.csu.edu.cn/", "学习资源"},
                {"图书检索", "馆藏检索与借阅", "https://opac.lib.csu.edu.cn/", "学习资源"},
                {"文新院站", "文学院新闻与通知", "https://wxxy.csu.edu.cn/", "校园生活"},
                {"空教室查询", "教学楼空闲教室", "http://122.207.98.160/nfc", "常用工具"},
                {"今日校园", "校历与通知（浏览器打开）", "https://www.csu.edu.cn/", "常用工具"},
        };

        private final DesktopPrefs prefs;
        private final JPanel grid = new JPanel();
        private String keyword = "";

        ServicesPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            Ui.TextInput search = Ui.input("搜索服务", 200);
            search.setPreferredSize(new Dimension(200, 36));
            search.addActionListener(event -> {
                keyword = search.getText().trim();
                render();
            });
            page.add(Ui.header("校园服务", "常用校园系统一站直达（浏览器打开）", search), BorderLayout.NORTH);

            grid.setOpaque(false);
            grid.setLayout(new GridLayout(0, 3, Ui.GAP, Ui.GAP));
            javax.swing.JScrollPane scroll = Ui.scroll(grid);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            page.add(scroll, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            render();
        }

        private void render() {
            grid.removeAll();
            String favorites = prefs.get("services.favorites", "");
            for (Object[] service : SERVICES) {
                String name = (String) service[0];
                if (!keyword.isEmpty() && !name.contains(keyword)
                        && !((String) service[1]).contains(keyword)) {
                    continue;
                }
                grid.add(tile((String) service[0], (String) service[1], (String) service[2],
                        (String) service[3], favorites.contains("|" + name + "|")));
            }
            grid.revalidate();
            grid.repaint();
        }

        private JComponent tile(String name, String description, String url, String category,
                                boolean favorite) {
            Ui.RoundPanel card = Ui.card();
            card.setLayout(new BorderLayout(0, 8));

            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            javax.swing.JLabel title = new javax.swing.JLabel(name);
            title.setFont(Ui.font(14, true));
            title.setForeground(Theme.TEXT);
            head.add(title, BorderLayout.WEST);
            Ui.FlatButton star = Ui.textButton(favorite ? "★" : "☆");
            star.setToolTipText("收藏");
            star.addActionListener(event -> {
                String current = prefs.get("services.favorites", "");
                String token = "|" + name + "|";
                if (current.contains(token)) {
                    current = current.replace(token, "|");
                } else {
                    current = current + token;
                }
                prefs.set("services.favorites", current);
                render();
            });
            head.add(star, BorderLayout.EAST);
            card.add(head, BorderLayout.NORTH);

            JPanel middle = new JPanel(new BorderLayout(0, 4));
            middle.setOpaque(false);
            javax.swing.JLabel desc = Ui.hint(description);
            middle.add(desc, BorderLayout.NORTH);
            middle.add(Ui.badge(category, "neutral"), BorderLayout.SOUTH);
            card.add(middle, BorderLayout.CENTER);

            Ui.FlatButton open = Ui.secondary("打开");
            open.addActionListener(event -> {
                try {
                    java.awt.Desktop.getDesktop().browse(new java.net.URI(url));
                    prefs.set("services.recent", "|" + name + "|" + prefs.get("services.recent", ""));
                } catch (Exception error) {
                    Ui.toast(this, "打开失败：" + Ui.describe(error), "error");
                }
            });
            card.add(open, BorderLayout.SOUTH);
            return card;
        }
    }

    // ==================================================================
    // 设置
    // ==================================================================

    static final class SettingsPage extends JPanel {
        private final DesktopPrefs prefs;
        private final JPanel content = new JPanel(new BorderLayout());
        private String section = "appearance";

        SettingsPage(DesktopPrefs prefs) {
            this.prefs = prefs;
            setLayout(new BorderLayout());
            setOpaque(false);
            build();
        }

        private void build() {
            removeAll();
            JPanel page = Ui.page();
            page.add(Ui.header("设置", "外观、账号、课表、通知与数据", null), BorderLayout.NORTH);

            JPanel columns = new JPanel(new BorderLayout(Ui.GAP, 0));
            columns.setOpaque(false);

            JPanel nav = new JPanel();
            nav.setOpaque(false);
            nav.setLayout(new javax.swing.BoxLayout(nav, javax.swing.BoxLayout.Y_AXIS));
            nav.setPreferredSize(new Dimension(190, 0));
            String[][] sections = {
                    {"appearance", "外观"}, {"account", "账号与安全"}, {"timetable", "课表"},
                    {"notify", "通知"}, {"runtime", "运行控制"}, {"data", "数据管理"},
                    {"about", "关于软件"}
            };
            for (String[] item : sections) {
                boolean active = item[0].equals(section);
                Ui.FlatButton button = active ? Ui.primary(item[1]) : Ui.textButton(item[1]);
                button.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
                button.setMaximumSize(new Dimension(180, 36));
                button.addActionListener(event -> {
                    section = item[0];
                    build();
                });
                nav.add(button);
                nav.add(Box.createVerticalStrut(4));
            }
            columns.add(nav, BorderLayout.WEST);

            content.removeAll();
            content.setOpaque(false);
            content.add(buildSection(), BorderLayout.NORTH);
            javax.swing.JScrollPane scroll = Ui.scroll(content);
            scroll.setOpaque(false);
            scroll.getViewport().setOpaque(false);
            columns.add(scroll, BorderLayout.CENTER);

            page.add(columns, BorderLayout.CENTER);
            add(page, BorderLayout.CENTER);
            revalidate();
            repaint();
        }

        private JComponent buildSection() {
            switch (section) {
                case "account":
                    return accountSection();
                case "timetable":
                    return timetableSection();
                case "notify":
                    return notifySection();
                case "runtime":
                    return runtimeSection();
                case "data":
                    return dataSection();
                case "about":
                    return aboutSection();
                default:
                    return appearanceSection();
            }
        }

        private Ui.RoundPanel appearanceSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));

            column.add(leftAlign(Ui.title("主题模式")));
            column.add(Box.createVerticalStrut(10));
            JPanel modes = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            modes.setOpaque(false);
            for (Theme.Mode mode : Theme.Mode.values()) {
                Ui.FlatButton button = Theme.mode == mode ? Ui.primary(mode.label)
                        : Ui.secondary(mode.label);
                button.addActionListener(event -> {
                    Theme.setMode(mode);
                    build();
                    Ui.toast(this, "已切换到" + mode.label, "success");
                });
                modes.add(button);
            }
            column.add(leftAlign(modes));
            column.add(Box.createVerticalStrut(18));

            column.add(leftAlign(Ui.title("字体大小")));
            column.add(Box.createVerticalStrut(10));
            String[] scales = {"85:小", "100:标准", "115:大", "125:特大"};
            JPanel scaleRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            scaleRow.setOpaque(false);
            for (String scale : scales) {
                int value = Integer.parseInt(scale.substring(0, scale.indexOf(':')));
                String label = scale.substring(scale.indexOf(':') + 1);
                Ui.FlatButton button = prefs.uiFontScale() == value ? Ui.primary(label)
                        : Ui.secondary(label);
                button.addActionListener(event -> {
                    prefs.setUiFontScale(value);
                    Theme.refresh();
                    build();
                });
                scaleRow.add(button);
            }
            column.add(leftAlign(scaleRow));
            column.add(Box.createVerticalStrut(18));

            javax.swing.JCheckBox compact = new javax.swing.JCheckBox("界面紧凑模式");
            compact.setOpaque(false);
            compact.setFont(Ui.font(13, false));
            compact.setForeground(Theme.TEXT2);
            compact.setSelected(prefs.uiCompact());
            compact.addActionListener(event -> {
                prefs.setUiCompact(compact.isSelected());
                Theme.refresh();
            });
            column.add(leftAlign(compact));
            column.add(Box.createVerticalStrut(12));

            JPanel startRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            startRow.setOpaque(false);
            startRow.add(Ui.subtitle("默认启动页面"));
            javax.swing.JComboBox<String> start = Ui.combo(new String[]{
                    "dashboard:首页", "timetable:课表", "checkin:打卡", "mail:邮箱"});
            start.setSelectedItem(prefs.uiStartPage().equals("timetable") ? "timetable:课表"
                    : prefs.uiStartPage().equals("checkin") ? "checkin:打卡"
                    : prefs.uiStartPage().equals("mail") ? "mail:邮箱" : "dashboard:首页");
            start.addActionListener(event -> {
                String value = String.valueOf(start.getSelectedItem());
                prefs.setUiStartPage(value.substring(0, value.indexOf(':')));
                Ui.toast(this, "默认启动页已保存", "success");
            });
            startRow.add(start);
            startRow.add(new javax.swing.JCheckBox("侧边栏折叠") {{
                setOpaque(false);
                setFont(Ui.font(13, false));
                setForeground(Theme.TEXT2);
                setSelected(prefs.uiSidebarCollapsed());
                addActionListener(event -> {
                    prefs.setUiSidebarCollapsed(isSelected());
                    Ui.toast(SettingsPage.this, "重启后生效", "info");
                });
            }});
            column.add(leftAlign(startRow));

            card.add(column, BorderLayout.CENTER);
            return card;
        }

        private static <T extends JComponent> T leftAlign(T component) {
            component.setAlignmentX(java.awt.Component.LEFT_ALIGNMENT);
            return component;
        }

        private Ui.RoundPanel accountSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            column.add(Ui.title("已保存账号"));
            column.add(Box.createVerticalStrut(10));
            List<String> accounts = prefs.accounts();
            if (accounts.isEmpty()) {
                column.add(Ui.emptyState("◌", "没有账号", "在打卡页添加学号与密码", null));
            } else {
                for (String account : accounts) {
                    String password = prefs.password(account);
                    boolean hasPassword = password != null && !password.isEmpty();
                    JPanel row = new JPanel(new BorderLayout());
                    row.setOpaque(false);
                    row.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));
                    javax.swing.JLabel id = new javax.swing.JLabel(Shell.maskId(account));
                    id.setFont(Ui.font(13, true));
                    id.setForeground(Theme.TEXT);
                    row.add(id, BorderLayout.WEST);
                    row.add(Ui.badge(hasPassword ? "凭据已加密保存" : "未保存凭据",
                            hasPassword ? "success" : "warning"), BorderLayout.EAST);
                    column.add(row);
                }
            }
            column.add(Box.createVerticalStrut(12));
            column.add(Ui.hint("凭据使用 AES-GCM 加密保存在本机配置目录，不会上传。"));
            column.add(Box.createVerticalStrut(10));
            Ui.FlatButton logout = Ui.danger("一键退出登录");
            logout.addActionListener(event -> {
                Object[] options = {"仅清除登录态与凭据", "彻底退出并清空本地数据", "取消"};
                int answer = javax.swing.JOptionPane.showOptionDialog(this,
                        "选择退出方式：\n"
                                + "· 仅清除登录态与凭据：清空所有密码、Cookie、令牌与缓存，保留课表与本地作业。\n"
                                + "· 彻底退出并清空本地数据：与手机版 4.9.6 一致，同时清空课表、作业、提醒与考试。",
                        "一键退出登录",
                        javax.swing.JOptionPane.DEFAULT_OPTION,
                        javax.swing.JOptionPane.WARNING_MESSAGE,
                        null, options, options[0]);
                if (answer != 0 && answer != 1) {
                    return;
                }
                boolean clearLocal = (answer == 1);
                int cleared = SessionLogout.logoutAll(prefs, clearLocal);
                DesktopApp.refreshAllAfterLogout();
                Ui.toast(this, clearLocal
                        ? "已彻底退出登录并清空本地数据（共清理 " + cleared + " 项）"
                        : "已退出登录并清除所有凭据与会话（共清理 " + cleared + " 项）", "success");
                build();
            });
            column.add(logout);
            card.add(column, BorderLayout.CENTER);
            return card;
        }

        private Ui.RoundPanel timetableSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            column.add(Ui.title("课表设置"));
            column.add(Box.createVerticalStrut(8));
            column.add(Ui.hint("开学日期、周数、节次、行高等精细设置在课表页「设置」中调整，此处提供快捷入口。"));
            column.add(Box.createVerticalStrut(12));
            Ui.FlatButton open = Ui.secondary("打开课表设置");
            open.addActionListener(event -> Ui.toast(this, "请到课表页点右上角「设置」", "info"));
            column.add(open);
            card.add(column, BorderLayout.CENTER);
            return card;
        }

        private Ui.RoundPanel notifySection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            column.add(Ui.title("通知与提醒"));
            column.add(Box.createVerticalStrut(10));
            Object[][] items = {
                    {"课程上课提醒", String.valueOf(prefs.courseReminderEnabled())},
                    {"打卡定时提醒", String.valueOf(prefs.autoEnabled())},
            };
            for (Object[] item : items) {
                javax.swing.JCheckBox box = new javax.swing.JCheckBox((String) item[0]);
                box.setOpaque(false);
                box.setFont(Ui.font(13, false));
                box.setForeground(Theme.TEXT2);
                box.setSelected(Boolean.parseBoolean((String) item[1]));
                box.addActionListener(event -> {
                    if (item[0].toString().startsWith("课程")) {
                        prefs.setCourseReminderEnabled(box.isSelected());
                    } else {
                        prefs.setAutoEnabled(box.isSelected());
                    }
                    Ui.toast(this, "已保存", "success");
                });
                column.add(box);
            }
            card.add(column, BorderLayout.CENTER);
            return card;
        }

        /** 运行控制：一键终止所有后台服务，让软件不再发挥作用。 */
        private Ui.RoundPanel runtimeSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            column.add(leftAlign(Ui.title("后台常驻与自启")));
            column.add(Box.createVerticalStrut(8));
            javax.swing.JCheckBox trayBox = new javax.swing.JCheckBox("关闭窗口时最小化到系统托盘（保持定时打卡与课前提醒运行）");
            trayBox.setOpaque(false);
            trayBox.setFont(Ui.font(13, false));
            trayBox.setForeground(Theme.TEXT);
            trayBox.setSelected(prefs.uiMinimizeToTray());
            trayBox.addActionListener(e -> {
                prefs.setUiMinimizeToTray(trayBox.isSelected());
                Ui.toast(this, trayBox.isSelected() ? "已开启最小化到托盘" : "关闭窗口将直接退出程序", "success");
            });
            column.add(leftAlign(trayBox));
            column.add(Box.createVerticalStrut(6));

            javax.swing.JCheckBox autoStartBox = new javax.swing.JCheckBox("开机自动启动中南管家（仅单文件 .exe 模式有效）");
            autoStartBox.setOpaque(false);
            autoStartBox.setFont(Ui.font(13, false));
            autoStartBox.setForeground(Theme.TEXT);
            autoStartBox.setSelected(prefs.uiAutoStart());
            autoStartBox.addActionListener(e -> {
                boolean want = autoStartBox.isSelected();
                String err = TraySupport.setAutoStart(want);
                if (!err.isEmpty()) {
                    autoStartBox.setSelected(!want);
                    Ui.toast(this, "设置失败：" + err, "warning");
                } else {
                    prefs.setUiAutoStart(want);
                    Ui.toast(this, want ? "已开启开机自启" : "已取消开机自启", "success");
                }
            });
            column.add(leftAlign(autoStartBox));
            column.add(Box.createVerticalStrut(18));

            column.add(leftAlign(Ui.title("终止所有软件服务")));
            column.add(Box.createVerticalStrut(8));
            column.add(Ui.hint("一键停止本程序在你电脑上的一切后台活动，并立即退出。"));
            column.add(Box.createVerticalStrut(10));
            String[] items = {
                    "· 关闭定时打卡（退出后也不会再自动打卡）",
                    "· 取消所有定时器与提醒任务",
                    "· 中断正在运行的登录 / 抓取 / 更新检查",
                    "· 直接退出程序（需手动重新打开才能再用）",
            };
            for (String item : items) {
                javax.swing.JLabel label = new javax.swing.JLabel(item);
                label.setFont(Ui.font(12, false));
                label.setForeground(Theme.TEXT2);
                column.add(label);
                column.add(Box.createVerticalStrut(4));
            }
            column.add(Box.createVerticalStrut(12));
            Ui.FlatButton stop = Ui.danger("立即终止所有服务并退出");
            stop.addActionListener(event -> {
                int answer = javax.swing.JOptionPane.showConfirmDialog(this,
                        "将立即：\n"
                                + "1. 关闭定时打卡与所有定时任务\n"
                                + "2. 中断正在进行的后台任务\n"
                                + "3. 退出程序\n\n"
                                + "完成后本程序在你电脑上不再有任何后台活动，\n"
                                + "需要重新打开才能继续使用。确定吗？",
                        "终止所有软件服务",
                        javax.swing.JOptionPane.YES_NO_OPTION,
                        javax.swing.JOptionPane.WARNING_MESSAGE);
                if (answer != javax.swing.JOptionPane.YES_OPTION) {
                    return;
                }
                DesktopRuntime.terminateAll(prefs);
            });
            column.add(stop);
            card.add(column, BorderLayout.CENTER);
            return card;
        }

        private Ui.RoundPanel dataSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            column.add(Ui.title("数据管理"));
            column.add(Box.createVerticalStrut(10));
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            row.setOpaque(false);
            Ui.FlatButton backup = Ui.secondary("导出配置备份");
            backup.addActionListener(event -> {
                javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
                chooser.setSelectedFile(new java.io.File("zhongnan-backup.properties"));
                if (chooser.showSaveDialog(this) == javax.swing.JFileChooser.APPROVE_OPTION) {
                    try {
                        prefs.backupTo(chooser.getSelectedFile());
                        Ui.toast(this, "备份已导出", "success");
                    } catch (Exception error) {
                        Ui.toast(this, "导出失败：" + Ui.describe(error), "error");
                    }
                }
            });
            Ui.FlatButton restore = Ui.secondary("恢复配置");
            restore.addActionListener(event -> {
                javax.swing.JFileChooser chooser = new javax.swing.JFileChooser();
                if (chooser.showOpenDialog(this) == javax.swing.JFileChooser.APPROVE_OPTION) {
                    try {
                        prefs.restoreFrom(chooser.getSelectedFile());
                        Ui.toast(this, "已恢复，建议重启软件", "success");
                    } catch (Exception error) {
                        Ui.toast(this, "恢复失败：" + Ui.describe(error), "error");
                    }
                }
            });
            row.add(backup);
            row.add(restore);
            column.add(row);
            column.add(Box.createVerticalStrut(12));
            column.add(Ui.hint("备份包含账号、课表、作业与设置；凭据以密文形式保存。"));
            card.add(column, BorderLayout.CENTER);
            return card;
        }


        /** 手动检查更新：有新版则下载并在退出后自动替换。 */
        private void checkUpdate() {
            Ui.toast(this, "正在检查更新…", "info");
            UpdateManager.check(prefs, (info, error) -> {
                if (error != null) {
                    javax.swing.JOptionPane.showMessageDialog(this,
                            "检查更新失败：\n" + error + "\n\n清单地址：\n"
                                    + UpdateManager.manifestUrl(prefs)
                                    + "\n\n可在下方「更新清单地址」改为可访问的地址。",
                            "检查更新", javax.swing.JOptionPane.WARNING_MESSAGE);
                    return;
                }
                if (info == null) {
                    Ui.toast(this, "已是最新版本 " + DesktopApp.VERSION, "success");
                    return;
                }
                StringBuilder message = new StringBuilder();
                message.append("新版本 ").append(info.version)
                        .append("（当前 ").append(DesktopApp.VERSION).append("）\n\n");
                if (!info.notes.isEmpty()) {
                    message.append(info.notes).append("\n\n");
                }
                message.append("下载完成后程序会自动退出，替换文件并重新启动；\n本地数据与配置全部保留。");
                int choice = javax.swing.JOptionPane.showConfirmDialog(this, message.toString(),
                        "发现新版本", javax.swing.JOptionPane.OK_CANCEL_OPTION,
                        javax.swing.JOptionPane.INFORMATION_MESSAGE);
                if (choice != javax.swing.JOptionPane.OK_OPTION) {
                    return;
                }
                downloadUpdate(info);
            });
        }

        private void downloadUpdate(UpdateManager.Info info) {
            final javax.swing.JDialog dialog = new javax.swing.JDialog(
                    (java.awt.Frame) javax.swing.SwingUtilities.getWindowAncestor(this),
                    "正在下载更新", true);
            final javax.swing.JLabel label = new javax.swing.JLabel("0%");
            label.setFont(Ui.font(14, true));
            javax.swing.JPanel panel = new javax.swing.JPanel(new java.awt.BorderLayout(0, 8));
            panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(18, 22, 16, 22));
            panel.add(new javax.swing.JLabel("正在下载 " + info.version + "…"),
                    java.awt.BorderLayout.NORTH);
            panel.add(label, java.awt.BorderLayout.CENTER);
            dialog.setContentPane(panel);
            dialog.setSize(360, 140);
            dialog.setLocationRelativeTo(this);

            Thread worker = new Thread(() -> {
                try {
                    java.io.File script = UpdateManager.downloadAndPrepare(prefs, info,
                            percent -> javax.swing.SwingUtilities.invokeLater(
                                    () -> label.setText(percent + "%")));
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        dialog.dispose();
                        javax.swing.JOptionPane.showMessageDialog(this,
                                "更新包已准备好。\n\n点击确定后程序将退出，\n"
                                        + "自动替换为 " + info.version + " 并重新启动。\n\n"
                                        + "脚本：" + script.getAbsolutePath(),
                                "准备就绪", javax.swing.JOptionPane.INFORMATION_MESSAGE);
                        try {
                            UpdateManager.launchUpdater(script);
                        } catch (Exception error) {
                            javax.swing.JOptionPane.showMessageDialog(this,
                                    "无法启动更新脚本：" + error.getMessage(), "更新失败",
                                    javax.swing.JOptionPane.ERROR_MESSAGE);
                            return;
                        }
                        System.exit(0);
                    });
                } catch (Exception error) {
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        dialog.dispose();
                        javax.swing.JOptionPane.showMessageDialog(this,
                                "下载失败：\n" + error.getMessage(), "更新失败",
                                javax.swing.JOptionPane.ERROR_MESSAGE);
                    });
                }
            }, "zn-update-download");
            worker.setDaemon(true);
            worker.start();
            dialog.setVisible(true);
        }

        /** 编辑更新清单地址（切换到自己仓库）。 */
        private void editManifestUrl() {
            String current = UpdateManager.manifestUrl(prefs);
            Object result = javax.swing.JOptionPane.showInputDialog(this,
                    "更新清单（version.json）地址：", "更新清单地址",
                    javax.swing.JOptionPane.PLAIN_MESSAGE, null, null, current);
            if (result == null) {
                return;
            }
            UpdateManager.setManifestUrl(prefs, String.valueOf(result));
            Ui.toast(this, "已保存清单地址", "success");
            build();
        }

        private Ui.RoundPanel aboutSection() {
            Ui.RoundPanel card = Ui.card();
            JPanel column = new JPanel();
            column.setOpaque(false);
            column.setLayout(new javax.swing.BoxLayout(column, javax.swing.BoxLayout.Y_AXIS));
            javax.swing.JLabel name = new javax.swing.JLabel("中南管家 · 电脑版");
            name.setFont(Ui.display(20));
            name.setForeground(Theme.TEXT);
            column.add(name);
            column.add(Box.createVerticalStrut(4));
            column.add(Ui.subtitle("CSU Assistant v" + DesktopApp.VERSION));
            column.add(Box.createVerticalStrut(14));
            column.add(Ui.hint("一站式校园生活管理平台：课表、打卡、校园卡、空教室、邮箱、借阅、作业与校园服务。"));
            column.add(Box.createVerticalStrut(10));
            column.add(Ui.hint("界面：Java Swing 自绘组件 · 主题：浅色/深色/跟随系统"));
            column.add(Box.createVerticalStrut(6));
            column.add(Ui.hint("依赖：org.json（JSON 解析）、Windows 运行时（jlink 精简 JRE）"));
            column.add(javax.swing.Box.createVerticalStrut(14));
            Ui.FlatButton check = Ui.secondary("检查更新");
            check.addActionListener(event -> checkUpdate());
            Ui.FlatButton manifest = Ui.textButton("更新清单地址");
            manifest.addActionListener(event -> editManifestUrl());
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            actions.setOpaque(false);
            actions.add(check);
            actions.add(manifest);
            column.add(actions);
            column.add(javax.swing.Box.createVerticalStrut(6));
            column.add(Ui.hint("当前清单：" + UpdateManager.manifestUrl(prefs)));
            card.add(column, BorderLayout.CENTER);
            return card;
        }
    }
}
