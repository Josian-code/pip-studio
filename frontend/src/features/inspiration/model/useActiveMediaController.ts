import { ref } from "vue";

const activeVideoKey = ref("");
let stopActiveVideo: (() => void) | null = null;
let activeAudio: HTMLMediaElement | null = null;

/** 页面级媒体协调器，保证只保留一个视频预览和一个音频播放实例。 */
export function useActiveMediaController() {
  function activateVideo(key: string, stop: () => void) {
    if (activeVideoKey.value !== key) stopActiveVideo?.();
    activeVideoKey.value = key;
    stopActiveVideo = stop;
  }

  function deactivateVideo(key?: string) {
    if (key && activeVideoKey.value !== key) return;
    stopActiveVideo?.();
    stopActiveVideo = null;
    activeVideoKey.value = "";
  }

  function activateAudio(element: HTMLMediaElement) {
    if (activeAudio && activeAudio !== element) {
      activeAudio.pause();
    }
    activeAudio = element;
  }

  function releaseAudio(element: HTMLMediaElement) {
    if (activeAudio === element) activeAudio = null;
  }

  function deactivateAudio() {
    activeAudio?.pause();
    activeAudio = null;
  }

  return {
    activeVideoKey,
    activateAudio,
    activateVideo,
    deactivateAudio,
    deactivateVideo,
    releaseAudio,
  };
}
