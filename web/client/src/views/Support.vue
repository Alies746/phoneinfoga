<template>
  <b-card class="mt-4 mx-auto" style="max-width: 860px">
    <template #header>
      <strong>Remote screen sharing</strong>
    </template>

    <b-alert show variant="info">
      This session is view-only. It does not request remote control and does not
      collect files or passwords.
    </b-alert>

    <div v-if="isOwner">
      <h5 class="mb-3">Share your screen</h5>

      <b-form-checkbox v-model="consent" class="mb-3">
        I understand that my selected screen or window will be visible to anyone
        with this session link.
      </b-form-checkbox>

      <div v-if="code" class="mb-3">
        <label class="d-block font-weight-bold">Session link</label>
        <b-input-group>
          <b-form-input
            :value="sessionLink"
            readonly
            @focus="$event.target.select()"
          />
          <b-input-group-append>
            <b-button variant="outline-secondary" @click="copyLink"
              >Copy</b-button
            >
          </b-input-group-append>
        </b-input-group>
        <small class="text-muted"
          >The link expires from the server after 30 minutes of
          inactivity.</small
        >
      </div>

      <b-button
        v-if="!sharing"
        variant="primary"
        :disabled="!consent"
        @click="startSharing"
      >
        Choose and share screen
      </b-button>
      <b-button v-else variant="danger" @click="stopSharing">
        Stop sharing
      </b-button>

      <div v-if="sharing" class="mt-3">
        <video
          ref="preview"
          autoplay
          muted
          playsinline
          class="w-100 border"
        ></video>
      </div>
    </div>

    <div v-else>
      <h5 class="mb-3">View shared screen</h5>
      <p>Only join a session created by someone you trust.</p>
      <video
        ref="viewer"
        autoplay
        playsinline
        class="w-100 border bg-dark"
      ></video>
    </div>

    <b-alert v-if="status" :variant="statusVariant" show class="mt-3">
      {{ status }}
    </b-alert>
  </b-card>
</template>

<script lang="ts">
import Vue from "vue";

interface SupportMessage {
  type: string;
  sdp?: RTCSessionDescriptionInit;
  candidate?: RTCIceCandidateInit;
  message?: string;
  role?: string;
}

export default Vue.extend({
  data: () => ({
    code: "",
    consent: false,
    sharing: false,
    status: "",
    statusVariant: "secondary",
    socket: null as WebSocket | null,
    peer: null as RTCPeerConnection | null,
    stream: null as MediaStream | null,
  }),
  computed: {
    isOwner(): boolean {
      return !this.$route.params.code;
    },
    sessionLink(): string {
      if (!this.code) return "";
      return `${window.location.origin}${window.location.pathname}#/support/${this.code}`;
    },
  },
  created() {
    if (this.isOwner) {
      this.code = this.createCode();
    } else {
      this.code = this.$route.params.code;
      this.viewerReady();
    }
  },
  beforeDestroy() {
    this.stopSharing();
  },
  methods: {
    createCode(): string {
      const bytes = new Uint32Array(4);
      if (window.crypto && window.crypto.getRandomValues) {
        window.crypto.getRandomValues(bytes);
      } else {
        for (let i = 0; i < bytes.length; i++)
          bytes[i] = Math.floor(Math.random() * 4294967296);
      }
      return Array.from(bytes)
        .map((value) => value.toString(36))
        .join("")
        .replace(/[^a-z0-9]/gi, "")
        .slice(0, 8)
        .toLowerCase();
    },
    websocketUrl(role: "owner" | "viewer"): string {
      const protocol = window.location.protocol === "https:" ? "wss:" : "ws:";
      return `${protocol}//${
        window.location.host
      }/api/support/ws?room=${encodeURIComponent(this.code)}&role=${role}`;
    },
    async copyLink(): Promise<void> {
      try {
        await navigator.clipboard.writeText(this.sessionLink);
        this.status = "Session link copied.";
        this.statusVariant = "success";
      } catch (_) {
        this.status = "Select the session link and copy it manually.";
        this.statusVariant = "warning";
      }
    },
    async startSharing(): Promise<void> {
      if (!navigator.mediaDevices || !navigator.mediaDevices.getDisplayMedia) {
        this.status = "Screen sharing is not supported by this browser.";
        this.statusVariant = "danger";
        return;
      }

      try {
        this.stream = await navigator.mediaDevices.getDisplayMedia({
          video: { cursor: "always" } as MediaTrackConstraints,
          audio: false,
        });
        this.sharing = true;
        this.status = "Screen selected. Waiting for the viewer.";
        this.statusVariant = "info";

        await this.$nextTick();
        const preview = this.$refs.preview as HTMLVideoElement;
        preview.srcObject = this.stream;

        this.setupPeer();
        const track = this.stream.getVideoTracks()[0];
        track.addEventListener("ended", () => this.stopSharing());
      } catch (error) {
        this.status = "Screen sharing was cancelled or blocked.";
        this.statusVariant = "warning";
      }
    },
    setupPeer(): void {
      this.peer = new RTCPeerConnection({
        iceServers: [{ urls: "stun:stun.l.google.com:19302" }],
      });
      const stream = this.stream;
      if (stream) {
        stream
          .getTracks()
          .forEach((track) => this.peer?.addTrack(track, stream));
      }

      this.peer.onicecandidate = (event) => {
        if (event.candidate)
          this.send({ type: "ice", candidate: event.candidate.toJSON() });
      };
      this.peer.onconnectionstatechange = () => {
        if (this.peer?.connectionState === "connected") {
          this.status = "Viewer connected. The session is view-only.";
          this.statusVariant = "success";
        }
      };

      this.socket = new WebSocket(this.websocketUrl("owner"));
      this.socket.onopen = () => this.send({ type: "owner_ready" });
      this.socket.onmessage = (event) =>
        this.handleOwnerMessage(JSON.parse(event.data));
      this.socket.onclose = () => {
        if (this.sharing) {
          this.status = "The signaling session ended.";
          this.statusVariant = "warning";
        }
      };
    },
    async handleOwnerMessage(message: SupportMessage): Promise<void> {
      if (message.type === "viewer_ready") {
        const offer = await this.peer?.createOffer();
        if (!offer) return;
        await this.peer?.setLocalDescription(offer);
        this.send({ type: "offer", sdp: offer });
      } else if (message.type === "answer" && message.sdp) {
        await this.peer?.setRemoteDescription(message.sdp);
      } else if (message.type === "ice" && message.candidate) {
        await this.peer?.addIceCandidate(message.candidate);
      } else if (message.type === "peer_left") {
        this.status = "The viewer disconnected.";
        this.statusVariant = "warning";
      } else if (message.type === "error" && message.message) {
        this.status = message.message;
        this.statusVariant = "danger";
      }
    },
    viewerReady(): void {
      this.status = "Connecting to the shared screen...";
      this.statusVariant = "info";
      this.peer = new RTCPeerConnection({
        iceServers: [{ urls: "stun:stun.l.google.com:19302" }],
      });
      this.peer.onicecandidate = (event) => {
        if (event.candidate)
          this.send({ type: "ice", candidate: event.candidate.toJSON() });
      };
      this.peer.ontrack = (event) => {
        const viewer = this.$refs.viewer as HTMLVideoElement;
        if (viewer) viewer.srcObject = event.streams[0];
        this.status = "Screen connected.";
        this.statusVariant = "success";
      };
      this.peer.onconnectionstatechange = () => {
        if (this.peer?.connectionState === "disconnected") {
          this.status = "The owner ended the sharing session.";
          this.statusVariant = "warning";
        }
      };

      this.socket = new WebSocket(this.websocketUrl("viewer"));
      this.socket.onopen = () => this.send({ type: "viewer_ready" });
      this.socket.onmessage = (event) =>
        this.handleViewerMessage(JSON.parse(event.data));
    },
    async handleViewerMessage(message: SupportMessage): Promise<void> {
      if (message.type === "offer" && message.sdp) {
        await this.peer?.setRemoteDescription(message.sdp);
        const answer = await this.peer?.createAnswer();
        if (!answer) return;
        await this.peer?.setLocalDescription(answer);
        this.send({ type: "answer", sdp: answer });
      } else if (message.type === "ice" && message.candidate) {
        await this.peer?.addIceCandidate(message.candidate);
      } else if (message.type === "peer_left") {
        this.status = "The owner ended the sharing session.";
        this.statusVariant = "warning";
      } else if (message.type === "error" && message.message) {
        this.status = message.message;
        this.statusVariant = "danger";
      }
    },
    send(message: object): void {
      if (this.socket?.readyState === WebSocket.OPEN) {
        this.socket.send(JSON.stringify(message));
      }
    },
    stopSharing(): void {
      if (this.stream) {
        this.stream.getTracks().forEach((track) => track.stop());
        this.stream = null;
      }
      this.peer?.close();
      this.peer = null;
      this.socket?.close();
      this.socket = null;
      this.sharing = false;
    },
  },
});
</script>
