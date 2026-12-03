<script setup lang="ts">
import { ref, watch } from 'vue';
import { useI18n } from 'vue-i18n';

import type { PodcastPlaylist, SolrResponse } from '../types/types.ts';

import parsePodcastXml from '../utils/XMLParser.ts';
import requestReceive, { ReceiveRequestError } from '../utils/requestReceive';
import requestSolr from '../utils/requestSolr.ts';
import { usePodcastsStore } from '../stores/podcasts.ts';

import LoadingState from '../components/LoadingState.vue';
import ErrorState from '../components/ErrorState.vue';
import PlaylistHeader from '../components/PlaylistHeader.vue';
import PlaylistEpisode from '../components/PlaylistEpisode.vue';
import NotFound from './NotFound.vue';

const props = defineProps<{
  podcastId: string;
}>();

const podcastsStore = usePodcastsStore();
const { t } = useI18n({ useScope: 'global' });

const isError = ref(false);
const isLoading = ref(false);
const isNotFound = ref(false);

const playlistMetadata = ref<PodcastPlaylist | null>(null);
let requestSequence = 0;

async function podcastExists(podcastId: string): Promise<boolean> {
  if (!/^dbt_mods_\d{8}$/.test(podcastId)) {
    return false;
  }

  const params = new URLSearchParams();
  params.append('fq', 'mods.genre:podcast_series');
  params.append('fq', `id:"${podcastId}"`);
  params.set('rows', '0');
  params.set('wt', 'json');

  const response = await requestSolr(params);
  const result = JSON.parse(response) as SolrResponse;

  return result.response.numFound > 0;
}

async function getPlaylistMetadata(): Promise<void> {
  const podcastId = props.podcastId;
  const requestId = ++requestSequence;
  const isCurrentRequest = () => requestId === requestSequence && podcastId === props.podcastId;

  isError.value = false;
  isNotFound.value = false;
  isLoading.value = true;
  playlistMetadata.value = null;

  try {
    const exists = await podcastExists(podcastId);

    if (!isCurrentRequest()) {
      return;
    }

    if (!exists) {
      isNotFound.value = true;
      return;
    }

    const xmlString = await requestReceive(podcastId);

    if (!isCurrentRequest()) {
      return;
    }

    const playlist = parsePodcastXml(xmlString);
    podcastsStore.cachePlaylist(podcastId, playlist);
    playlistMetadata.value = playlist;
  } catch (err) {
    if (!isCurrentRequest()) {
      return;
    }

    if (err instanceof ReceiveRequestError && err.status === 404) {
      isNotFound.value = true;
      return;
    }

    console.error('Podcastdaten konnten nicht geladen werden:', err);
    isError.value = true;
  } finally {
    if (isCurrentRequest()) {
      isLoading.value = false;
    }
  }
}

watch(
  () => props.podcastId,
  () => {
    getPlaylistMetadata();
    window.scrollTo(0, 0);
  },
  { immediate: true },
);
</script>

<template>
  <NotFound v-if="isNotFound" />

  <section v-else class="pb-5" aria-labelledby="podcast-title">
    <RouterLink
        :to="{ name: 'podcasts' }"
        class="text-success"
    >
      &larr; {{ t('podcast.navigation.toOverview') }}
    </RouterLink>

    <LoadingState v-if="isLoading" />

    <ErrorState v-else-if="isError" @retry="getPlaylistMetadata" />

    <section v-else-if="playlistMetadata" id="playlist-content">
      <PlaylistHeader :podcast-id="podcastId" :playlist-metadata="playlistMetadata"/>

      <PlaylistEpisode :podcast-id="podcastId" :playlist-metadata="playlistMetadata"/>
    </section>
  </section>
</template>
