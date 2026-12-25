package com.jobmate.uiprobe;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 流程本地持久化：应用私有目录下的 JSON 文件，无第三方库。
 * v2.0.0 起修订 v1.2.0「不落盘」约束：流程与录制草稿保存在本机，
 * 仍不联网、不上传，allowBackup=false 不变。
 */
final class FlowStore {
    private static final String FLOWS_FILE = "flows.json";
    private static final String FOLDERS_FILE = "folders.json";
    private static final String DRAFT_FILE = "recording-draft.json";
    private static final String WORKFLOWS_FILE = "workflows.json";
    private static final String SCHEDULES_FILE = "schedules.json";
    private static final String REPLAY_FILE = "replay-record.json";
    private static final String VARIABLES_FILE = "variables.json";

    private FlowStore() {
    }

    static List<Flow> loadFlows(Context context) {
        String json = read(new File(context.getFilesDir(), FLOWS_FILE));
        if (json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            List<Flow> flows = FlowJson.flowsFromJson(json);
            for (Flow flow : flows) {
                List<FlowStep> cleaned = ReplayLogic.cleanSystemOverlayArtifacts(flow.steps);
                if (cleaned.size() != flow.steps.size()) {
                    flow.steps.clear();
                    flow.steps.addAll(cleaned);
                }
            }
            return flows;
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    static boolean saveFlows(Context context, List<Flow> flows) {
        return write(new File(context.getFilesDir(), FLOWS_FILE), FlowJson.flowsToJson(flows));
    }

    static List<FlowFolder> loadFolders(Context context) {
        String json = read(new File(context.getFilesDir(), FOLDERS_FILE));
        if (json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return FlowJson.foldersFromJson(json);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    static boolean saveFolders(Context context, List<FlowFolder> folders) {
        return write(new File(context.getFilesDir(), FOLDERS_FILE),
                FlowJson.foldersToJson(folders));
    }

    static Flow loadDraft(Context context) {
        String json = read(new File(context.getFilesDir(), DRAFT_FILE));
        if (json.isEmpty()) {
            return null;
        }
        try {
            Flow draft = FlowJson.flowFromJson(json);
            return draft != null && !draft.steps.isEmpty() ? draft : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    static void saveDraft(Context context, Flow draft) {
        if (draft == null || draft.steps.isEmpty()) {
            clearDraft(context);
            return;
        }
        write(new File(context.getFilesDir(), DRAFT_FILE), FlowJson.flowToJson(draft));
    }

    static void clearDraft(Context context) {
        File file = new File(context.getFilesDir(), DRAFT_FILE);
        if (file.exists() && !file.delete()) {
            // 删除失败时下次启动仍会提示恢复，用户可手动丢弃。
        }
    }


    static List<Workflow> loadWorkflows(Context context) {
        String json = read(new File(context.getFilesDir(), WORKFLOWS_FILE));
        if (json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return FlowJson.workflowsFromJson(json);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    static boolean saveWorkflows(Context context, List<Workflow> workflows) {
        return write(new File(context.getFilesDir(), WORKFLOWS_FILE),
                FlowJson.workflowsToJson(workflows));
    }

    static List<ScheduleTask> loadSchedules(Context context) {
        String json = read(new File(context.getFilesDir(), SCHEDULES_FILE));
        if (json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return FlowJson.schedulesFromJson(json);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    static boolean saveSchedules(Context context, List<ScheduleTask> tasks) {
        return write(new File(context.getFilesDir(), SCHEDULES_FILE),
                FlowJson.schedulesToJson(tasks));
    }

    static List<FlowVariable> loadVariables(Context context) {
        String json = read(new File(context.getFilesDir(), VARIABLES_FILE));
        if (json.isEmpty()) {
            return new ArrayList<>();
        }
        try {
            return FlowJson.variablesFromJson(json);
        } catch (RuntimeException e) {
            return new ArrayList<>();
        }
    }

    static boolean saveVariables(Context context, List<FlowVariable> variables) {
        return write(new File(context.getFilesDir(), VARIABLES_FILE),
                FlowJson.variablesToJson(variables));
    }

    static void saveReplayRecord(Context context, String title, List<String> lines) {
        write(new File(context.getFilesDir(), REPLAY_FILE),
                FlowJson.replayRecordToJson(title, System.currentTimeMillis(), lines));
    }

    private static String read(File file) {
        if (!file.exists()) {
            return "";
        }
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[(int) Math.min(file.length(), 4 * 1024 * 1024)];
            int read = 0;
            while (read < buffer.length) {
                int n = in.read(buffer, read, buffer.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            return new String(buffer, 0, read, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean write(File file, String content) {
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return false;
        }
        if (!temp.renameTo(file)) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(content.getBytes(StandardCharsets.UTF_8));
                return true;
            } catch (IOException e) {
                return false;
            }
        }
        return true;
    }
}
