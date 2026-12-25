import type { CapacitorConfig } from "@capacitor/cli";

const config: CapacitorConfig = {
  appId: "id.web.bimasoft.vocechat",
  appName: "VoceChat",
  webDir: "build",
  server: {
    androidScheme: "https",
  },
  plugins: {
    PushNotifications: {
      presentationOptions: ["badge"],
    },
  },
};

export default config;
