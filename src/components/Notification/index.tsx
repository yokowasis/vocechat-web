import { memo, useEffect } from "react";
import { useNavigate } from "react-router-dom";

import { isNative, vapidKey } from "@/app/config";
import { useUpdateDeviceTokenMutation } from "@/app/services/auth";
import { useAppSelector } from "@/app/store";
import useDeviceToken from "./useDeviceToken";

let updatedKey = "";
let updating = false;
const Notification = () => {
  const navigateTo = useNavigate();
  const uid = useAppSelector((store) => store.authData.user?.uid ?? 0);
  const token = useDeviceToken(vapidKey);
  const [updateDeviceToken] = useUpdateDeviceTokenMutation();
  useEffect(() => {
    const updateToken = async (token: string) => {
      if (!token || !uid) return;
      const key = `${uid}:${token}`;
      if (updating || updatedKey === key) return;
      try {
        updating = true;
        await updateDeviceToken(token).unwrap();
        updatedKey = key;
      } catch (err) {
        console.warn("Failed to update FCM device token", err);
      } finally {
        updating = false;
      }
    };
    updateToken(token as string);
  }, [token, uid]);

  useEffect(() => {
    if (isNative()) return;
    const handleServiceWorkerMessage = (event: MessageEvent) => {
      const { newPath } = event.data;
      if (newPath && document.hidden) {
        navigateTo(newPath);
      }
    };
    // https only
    navigator.serviceWorker?.addEventListener("message", handleServiceWorkerMessage);
    return () => {
      navigator.serviceWorker?.removeEventListener("message", handleServiceWorkerMessage);
    };
  }, []);

  return null;
};

export default memo(Notification);
