<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="3.0"
  xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
  xmlns:xlink="http://www.w3.org/1999/xlink"
  exclude-result-prefixes="xlink">

  <xsl:import href="resource:xslt/mycoreobject-podcast.xsl" />
  <xsl:mode name="selectedPodcastContent" on-no-match="shallow-copy" />

  <xsl:template match="child" mode="item">
    <xsl:variable name="id" select="@xlink:href" />
    <xsl:variable name="episode" select="document(concat('mcrobject:', $id))/mycoreobject" />
    <xsl:if test="$episode/service/servstates/servstate[@classid='state']/@categid = 'published'">
      <xsl:variable name="audio" select="document(concat('dbtPodcastAudio:', $id))/podcastAudio[@derivate]" />
      <xsl:choose>
        <xsl:when test="$audio">
          <!-- MIR validates one content link per RSS item. Keep the selected link in the feed input only. -->
          <xsl:variable name="selectedEpisode" as="document-node()">
            <xsl:document>
              <xsl:apply-templates select="$episode" mode="selectedPodcastContent">
                <xsl:with-param name="audio" select="$audio" tunnel="yes" />
              </xsl:apply-templates>
            </xsl:document>
          </xsl:variable>
          <xsl:apply-templates select="$selectedEpisode/mycoreobject" mode="item">
            <xsl:with-param name="audio" select="$audio" tunnel="yes" />
          </xsl:apply-templates>
        </xsl:when>
        <xsl:otherwise>
          <xsl:comment select="concat('Podcast episode ', $id, ' has no supported content audio file.')" />
        </xsl:otherwise>
      </xsl:choose>
    </xsl:if>
  </xsl:template>

  <xsl:template match="structure/derobjects/derobject[classification/@categid='content']" mode="selectedPodcastContent">
    <xsl:param name="audio" as="element(podcastAudio)" tunnel="yes" />
    <xsl:if test="@xlink:href = $audio/@derivate">
      <xsl:copy-of select="." />
    </xsl:if>
  </xsl:template>

  <xsl:template match="mycoreobject" mode="enclosure">
    <xsl:param name="audio" as="element(podcastAudio)" tunnel="yes" />
    <xsl:variable name="path" select="string-join(tokenize($audio/@path, '/') ! encode-for-uri(.), '/')" />
    <enclosure url="{$WebApplicationBaseURL}api/v2/objects/{@ID}/derivates/{$audio/@derivate}/contents/{$path}"
               length="{$audio/@length}" type="{$audio/@type}" />
  </xsl:template>
</xsl:stylesheet>
