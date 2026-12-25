import { createSlice, PayloadAction } from "@reduxjs/toolkit";

import { ChatContext } from "@/types/common";
import { resetAuthData } from "./auth.data";

export type IncomingCallInvite = {
  mid: number;
  url: string;
  fromUid: number;
  context: ChatContext;
  // dm: peer uid; channel: gid
  targetId: number;
  createdAt: number;
  callerName?: string;
};

interface State {
  active: boolean;
  invite: IncomingCallInvite | null;
}

const initialState: State = {
  active: false,
  invite: null,
};

const callSlice = createSlice({
  name: "incomingCall",
  initialState,
  reducers: {
    receiveIncomingCall(state, { payload }: PayloadAction<IncomingCallInvite>) {
      if (state.active && state.invite?.mid === payload.mid) return;
      state.active = true;
      state.invite = payload;
    },
    dismissIncomingCall(state) {
      state.active = false;
      state.invite = null;
    },
  },
  extraReducers: (builder) => {
    builder.addCase(resetAuthData, () => initialState);
  },
});

export const { receiveIncomingCall, dismissIncomingCall } = callSlice.actions;
export default callSlice.reducer;
