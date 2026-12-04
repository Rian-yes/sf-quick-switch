package nocom.rian.sfquickswitch;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;
import android.view.KeyEvent;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

public class HookEntry extends XposedModule {
    private static final String TAG = "SFQuickSwitch";
    private static final String SECURE_FOLDER_PKG = "com.samsung.knox.securefolder";
    private static final String SETTINGS_PKG = "com.android.settings";
    private static final String QUICKSWITCH_ACTIVITY = "com.samsung.knox.securefolder.quickswitch.QuickSwitchActivity";

    @Override
    public void onSystemServerStarting(XposedModuleInterface.SystemServerStartingParam param) {
        hookSystemServer(param.getClassLoader());
    }

    @Override
    public void onPackageLoaded(XposedModuleInterface.PackageLoadedParam param) {
        String pkg = param.getPackageName();
        if (SECURE_FOLDER_PKG.equals(pkg)) {
            hookSecureFolder(param.getDefaultClassLoader());
        } else if (SETTINGS_PKG.equals(pkg)) {
            hookSettings(param.getDefaultClassLoader());
        }
    }

    private void hookSettings(ClassLoader cl) {
        String[] classes = {
            "com.samsung.android.settings.usefulfeature.functionkey.FunctionKeyInfo",
            "com.samsung.android.settings.usefulfeature.functionkey.FunctionKeySettings",
            "com.samsung.android.settings.usefulfeature.UsefulfeatureUtils"
        };
        for (String clsName : classes) {
            try {
                Class<?> c = cl.loadClass(clsName);
                for (Method m : c.getDeclaredMethods()) {
                    if (m.getName().contains("QuickSwitchToSecureFolderSupported")
                        && (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class)) {
                        hook(m).intercept(chain -> true);
                        log(Log.INFO, TAG, "Hooked " + clsName + "." + m.getName() + "() -> true");
                    }
                }
            } catch (Throwable ignored) {}
        }
    }

    private void hookSystemServer(ClassLoader cl) {
        try {
            Class<?> skCls = cl.loadClass("com.android.server.policy.SideKeyDoublePress");
            for (Method m : skCls.getDeclaredMethods()) {
                if (!"launch".equals(m.getName())) continue;
                hook(m).intercept(chain -> {
                    try {
                        Context ctx = null;
                        for (Object arg : chain.getArgs()) {
                            if (arg instanceof Context) {
                                ctx = (Context) arg;
                                break;
                            }
                            if (arg != null && ctx == null) {
                                try {
                                    Field ctxField = arg.getClass().getDeclaredField("mContext");
                                    ctxField.setAccessible(true);
                                    Object val = ctxField.get(arg);
                                    if (val instanceof Context) ctx = (Context) val;
                                } catch (Throwable ignored) {}
                            }
                        }
                        if (ctx != null && Settings.Global.getInt(ctx.getContentResolver(), "function_key_config_doublepress_type", -1) == 3) {
                            if (tryQuickSwitch(ctx)) {
                                log(Log.INFO, TAG, "SideKeyDoublePress.launch -> direct quick switch (type=3)");
                                return null;
                            }
                            Intent i = new Intent();
                            i.setClassName(SECURE_FOLDER_PKG, QUICKSWITCH_ACTIVITY);
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            ctx.startActivity(i);
                            log(Log.INFO, TAG, "SideKeyDoublePress.launch -> QuickSwitchActivity fallback (type=3)");
                            return null;
                        }
                    } catch (Throwable t) {
                        log(Log.ERROR, TAG, "SideKeyDoublePress.launch hook error", t);
                    }
                    return chain.proceed();
                });
            }
            log(Log.INFO, TAG, "Hooked SideKeyDoublePress.launch");
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "Failed to hook SideKeyDoublePress.launch", t);
        }
    }

    private void hookSecureFolder(ClassLoader cl) {
        try {
            Class<?> prefCls = cl.loadClass(
                "com.samsung.knox.settings.securefolder.preference.data.preferences.QuickPreferenceData"
            );
            hook(prefCls.getDeclaredMethod("isVisible")).intercept(chain -> true);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "Failed to hook QuickPreferenceData", t);
        }

        try {
            Class<?> cls = cl.loadClass(QUICKSWITCH_ACTIVITY);
            Method target = cls.getDeclaredMethod("startLauncherActivity");
            hook(target).intercept(chain -> {
                Activity activity = (Activity) chain.getThisObject();
                try {
                    if (tryQuickSwitch(activity)) {
                        activity.finish();
                        return null;
                    }
                } catch (Throwable t) {
                    log(Log.ERROR, TAG, "QuickSwitch failed, falling back", t);
                }
                return chain.proceed();
            });
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "Failed to hook QuickSwitchActivity", t);
        }
    }

    private boolean tryQuickSwitch(Context context) throws Throwable {
        String targetPkg = null;
        int currentUserId = 0;

        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                @SuppressWarnings("deprecation")
                List<ActivityManager.RunningTaskInfo> tasks = am.getRunningTasks(1);
                if (tasks != null && !tasks.isEmpty()) {
                    ActivityManager.RunningTaskInfo topTask = tasks.get(0);
                    if (topTask.topActivity != null) {
                        targetPkg = topTask.topActivity.getPackageName();
                        currentUserId = getTaskUserId(topTask);
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (targetPkg == null) {
            return false;
        }

        int sfUserId = getSecureFolderUserId(context);
        int targetUserId = (currentUserId == sfUserId) ? 0 : sfUserId;

        UserHandle targetUser = getUserHandle(targetUserId);
        if (targetUser == null) return false;

        Intent launchIntent = null;
        try {
            Context targetCtx = (targetUserId == 0)
                ? context
                : (Context) Context.class
                    .getMethod("createPackageContextAsUser", String.class, int.class, UserHandle.class)
                    .invoke(context, SECURE_FOLDER_PKG, 0, targetUser);
            launchIntent = targetCtx.getPackageManager().getLaunchIntentForPackage(targetPkg);
        } catch (Throwable ignored) {}
        if (launchIntent == null) {
            launchIntent = context.getPackageManager().getLaunchIntentForPackage(targetPkg);
        }
        if (launchIntent == null) {
            showToast(context, "This app has no counterpart app in other user");
            return true;
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        try {
            Method startAsUser = Context.class.getMethod("startActivityAsUser", Intent.class, UserHandle.class);
            startAsUser.invoke(context, launchIntent, targetUser);
            return true;
        } catch (Throwable t) {
            showToast(context, "This app has no counterpart app in other user");
            log(Log.ERROR, TAG, "Failed to start " + targetPkg + " in user " + targetUserId, t);
            return true;
        }
    }

    private void showToast(Context context, String message) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        );
    }

    private int getSecureFolderUserId(Context context) {
        try {
            Object um = context.getSystemService(Context.USER_SERVICE);
            if (um != null) {
                @SuppressWarnings("unchecked")
                List<Object> users = (List<Object>) um.getClass().getMethod("getUsers").invoke(um);
                if (users != null) {
                    for (Object u : users) {
                        int id = u.getClass().getField("id").getInt(u);
                        if (id >= 150 && id < 160) {
                            return id;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return 150;
    }

    private int getTaskUserId(ActivityManager.RunningTaskInfo task) {
        try {
            return task.getClass().getField("userId").getInt(task);
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private UserHandle getUserHandle(int userId) {
        try {
            Method of = UserHandle.class.getMethod("of", int.class);
            return (UserHandle) of.invoke(null, userId);
        } catch (Throwable t) {
            log(Log.ERROR, TAG, "UserHandle.of failed", t);
            return null;
        }
    }
}
