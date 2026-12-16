// CSS order matters: video.js first, then DBT's player styles override it
import "video.js/dist/video-js.min.css";
import "../scss/player.scss";

// @ts-ignore
import videojs from "video.js";

import { Player } from "./_player/player";

(<any>window).videojs = videojs;
(<any>window).mediaPlayer = function (url: string, playerId: string | null, options: { [key: string]: string }) {
  return new Player(url, playerId, false, options);
};
