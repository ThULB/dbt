// CSS only: video.js itself (JS) is loaded by the page from dbt/assets/video.js/video.min.js
// CSS order matters: video.js first, then DBT's player styles override it
import "video.js/dist/video-js.min.css";
import "../scss/player-small.scss";

import { Player } from "./_player/player";

(<any>window).mediaPlayer = function (url: string, playerId: string | null, options: { [key: string]: string }) {
  return new Player(url, playerId, false, options);
};