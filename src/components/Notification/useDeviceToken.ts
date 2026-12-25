import { useEffect, useState } from "react";
import { getApp, getApps, initializeApp } from "firebase/app";
import { getMessaging, getToken, isSupported } from "firebase/messaging";
import { PushNotifications } from "@capacitor/push-notifications";

import { firebaseConfig, isNative, KEY_DEVICE_TOKEN } from "@/app/config";

// 全局只请求一次,多个挂载点共享同一结果;失败也缓存,不重试
let tokenPromise: Promise<string> | null = null;

const requestDeviceToken = (vapidKey: string) => {
  if (!tokenPromise) {
    tokenPromise = (async () => {
      // isSupported 内部探测 IndexedDB,iOS Safari 下可能永不 resolve,须超时兜底
      const supported = await Promise.race([
        isSupported().catch(() => false),
        new Promise<boolean>((resolve) => {
          setTimeout(() => resolve(false), 10 * 1000);
        })
      ]);
      if (!supported) {
        console.info("Firebase messaging is not supported in this browser.");
        return "";
      }
      const app = getApps().length ? getApp() : initializeApp(firebaseConfig);
      const currentToken = await getToken(getMessaging(app), { vapidKey });
      if (!currentToken) {
        // Show permission request UI
        console.info("No registration token available. Request permission to generate one.");
      }
      return currentToken || "";
    })().catch((err) => {
      console.info("An error occurred while retrieving token. ", err);
      return "";
    });
  }
  return tokenPromise;
};

// ---- Native FCM (Capacitor PushNotifications) ----
let nativeInitialized = false;
let nativeTokenPromise: Promise<string> | null = null;
let nativeResolve: ((token: string) => void) | null = null;
let cachedNativeToken = "";
const nativeListeners = new Set<(token: string) => void>();

const notifyNativeListeners = (token: string) => {
  cachedNativeToken = token;
  localStorage.setItem(KEY_DEVICE_TOKEN, token);
  nativeListeners.forEach((listener) => listener(token));
};

const initNativePush = () => {
  if (nativeInitialized) return;
  nativeInitialized = true;
  PushNotifications.addListener("registration", (token) => {
    const value = token?.value || "";
    if (!value) return;
    if (nativeResolve) {
      const resolve = nativeResolve;
      nativeResolve = null;
      resolve(value);
    }
    notifyNativeListeners(value);
  }).catch((err) => console.warn("registration listener failed", err));
  PushNotifications.addListener("registrationError", (err) => {
    console.warn("FCM registration error", err);
    if (nativeResolve) {
      const resolve = nativeResolve;
      nativeResolve = null;
      resolve("");
    }
  }).catch((err) => console.warn("registrationError listener failed", err));
};

const requestNativeDeviceToken = () => {
  if (cachedNativeToken) return Promise.resolve(cachedNativeToken);
  if (!nativeTokenPromise) {
    initNativePush();
    nativeTokenPromise = (async () => {
      try {
        const permission = await PushNotifications.requestPermissions();
        if (permission.receive !== "granted") {
          console.info("Push notification permission not granted");
          return "";
        }
        const token = await new Promise<string>((resolve) => {
          let resolved = false;
          const finish = (value: string) => {
            if (resolved) return;
            resolved = true;
            clearTimeout(timer);
            nativeResolve = null;
            resolve(value);
          };
          const timer = setTimeout(() => {
            finish("");
          }, 15000);
          nativeResolve = finish;
          PushNotifications.register().catch((err) => {
            console.warn("PushNotifications.register failed", err);
            finish("");
          });
        });
        if (!token) {
          // Allow a later retry (e.g. after user grants permission in settings)
          nativeTokenPromise = null;
        }
        return token;
      } catch (err) {
        console.warn("Native push token error", err);
        nativeTokenPromise = null;
        return "";
      }
    })();
  }
  return nativeTokenPromise;
};

const useDeviceToken = (vapidKey: string) => {
  const [token, setToken] = useState<string>(() =>
    isNative() ? localStorage.getItem(KEY_DEVICE_TOKEN) || "" : ""
  );
  useEffect(() => {
    if (token) {
      localStorage.setItem(KEY_DEVICE_TOKEN, token);
    }
  }, [token]);

  useEffect(() => {
    if (isNative()) {
      let cancelled = false;
      const handleToken = (value: string) => {
        if (!cancelled && value) {
          setToken(value);
        }
      };
      nativeListeners.add(handleToken);
      requestNativeDeviceToken().then((value) => {
        if (value && !cancelled) {
          setToken(value);
        }
      });
      const retryOnVisible = () => {
        if (document.visibilityState === "visible" && !cachedNativeToken) {
          requestNativeDeviceToken().then((value) => {
            if (value && !cancelled) {
              setToken(value);
            }
          });
        }
      };
      document.addEventListener("visibilitychange", retryOnVisible);
      return () => {
        cancelled = true;
        nativeListeners.delete(handleToken);
        document.removeEventListener("visibilitychange", retryOnVisible);
      };
    }
    // https only
    if (!navigator.serviceWorker) return;
    let cancelled = false;
    requestDeviceToken(vapidKey).then((currentToken) => {
      if (currentToken && !cancelled) {
        setToken(currentToken);
      }
    });
    return () => {
      cancelled = true;
    };
  }, [vapidKey]);

  return token;
};

export default useDeviceToken;
