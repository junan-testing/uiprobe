package com.jobmate.uiprobe;

/**
 * 录制期间的前台包状态。
 * 开始新录制时必须先 reset，否则上一次录制留下的目标包会让“启动应用”步骤被漏记。
 */
final class RecordingForeground {
    private String packageName = "";

    void reset(String currentPackage) {
        packageName = currentPackage == null ? "" : currentPackage;
    }

    String current() {
        return packageName;
    }

    /** 返回 true 表示这是一个新的前台应用，应记录一条启动步骤。 */
    boolean onForeground(String nextPackage) {
        if (nextPackage == null || nextPackage.isEmpty() || nextPackage.equals(packageName)) {
            return false;
        }
        packageName = nextPackage;
        return true;
    }
}
