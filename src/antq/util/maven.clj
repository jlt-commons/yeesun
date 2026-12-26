(ns ^:no-doc antq.util.maven
  (:require
   [antq.constant :as const]
   [antq.impl.antq-meta :as antq-meta]
   [antq.impl.resolver :as resolver]
   [antq.log :as log]
   [antq.util.file :as u.file]
   [antq.util.ver :as u.ver]
   [antq.util.xml :as u.xml]
   [babashka.fs :as fs]
   [babashka.http-client :as http]
   [clojure.java.io :as io]
   [clojure.string :as str])
  (:import
   (java.time
    ZonedDateTime)
   (java.time.format
    DateTimeFormatter)))

(def default-repos
  {"central" {:url "https://repo1.maven.org/maven2/"}
   "clojars" {:url "https://repo.clojars.org/"}})

(defn snapshot?
  [s]
  (if s
    (or (str/includes? (str/lower-case s) "snapshot")
        (u.ver/timestamped-snapshot? s))
    false))

(defn read-pom
  "Returns the url and scm url of a POM file as a map."
  [^java.io.File file]
  (let [content (:content (resolver/parse-xml (slurp file)))
        scm (first (u.xml/get-tags :scm content))]
    {:url (some-> (u.xml/get-value :url content) str/trim not-empty)
     :scm-url (some-> (when scm (u.xml/get-value :url (:content scm))) str/trim not-empty)}))

(defn- get-local-versions*
  [name]
  (let [sep (System/getProperty "file.separator")
        path (-> (str name)
                 (str/replace "/" sep)
                 (str/replace "." sep))
        file (io/file (u.file/home) ".m2" "repository" path "maven-metadata-local.xml")]
    (when (.exists file)
      (try
        (->> (slurp file)
             (resolver/parse-xml)
             (xml-seq)
             (u.xml/get-tags :version)
             (map (comp first :content)))
        (catch Exception ex
          (log/debug (str "Failed to get local versions for "
                          name
                          " from "
                          (.getAbsolutePath file)
                          " because: "
                          (.getMessage ex)))
          nil)))))

(def get-local-versions
  (memoize get-local-versions*))

(defn- repository-versions
  "Returns nil, with a warning, when the repository can't be read."
  [[id repo] lib]
  (try
    (fs/with-temp-dir [dir {}]
      (some->> (resolver/fetch! {id repo}
                                (str (resolver/lib-path lib) "/maven-metadata.xml")
                                (fs/file dir "maven-metadata.xml"))
               slurp
               resolver/parse-xml
               xml-seq
               (u.xml/get-tags :version)
               (mapv (comp first :content))))
    (catch Exception ex
      (log/warn (str "Failed to get the versions of " lib " from " id ": " (ex-message ex))))))

(defn get-versions
  "Returns the versions of `name` in all of the repositories."
  [name {:keys [repositories]}]
  (let [lib (cond-> name (string? name) symbol)]
    (->> repositories
         (filter (comp :url val))
         (mapcat #(repository-versions % lib))
         (distinct)
         (vec))))

(defn pom-url
  "Returns the URL of the POM of `version` in the repository at `repo-url`.
  A classifier in `dep-name` (`lib$natives-linux`) is dropped: all classifiers share one POM."
  [repo-url dep-name version]
  (let [[group-id artifact-id] (-> (str/replace dep-name #"\$.*" "")
                                   (str/split #"/" 2))
        artifact-id (or artifact-id group-id)]
    (str (str/replace repo-url #"/+$" "") "/"
         (str/replace group-id "." "/") "/" artifact-id "/" version "/"
         artifact-id "-" version ".pom")))

(def ^:private http-client
  (http/client (-> http/default-client-opts
                   (assoc :connect-timeout const/maven-timeout-msec))))

(defn- header
  "Case-insensitive lookup of response header `keyname`."
  [resp ^String keyname]
  (some (fn [[k v]] (when (.equalsIgnoreCase keyname k) v))
        (:headers resp)))

(defn last-modified
  "Returns the `Last-Modified` header of `url` as an Instant, or nil if it can't be read."
  [url]
  (try
    (let [resp (http/head url
                          {:client http-client
                           :timeout const/maven-timeout-msec
                           :headers {:user-agent antq-meta/user-agent}
                           :throw false})]
      (when (= 200 (:status resp))
        (when-let [lm (header resp "last-modified")]
          (-> (ZonedDateTime/parse lm DateTimeFormatter/RFC_1123_DATE_TIME)
              .toInstant))))
    (catch Exception _ nil)))

(defn- release-date*
  [repositories dep-name version]
  (or (some (fn [{:keys [url]}]
              (when url
                (last-modified (pom-url url dep-name version))))
            (vals repositories))
      (do (log/debug (str "Failed to get the release date of " dep-name " " version
                          " from the repositories " (str/join ", " (keys repositories))))
          nil)))

(def release-date
  "Returns the release date of a version as an Instant, or nil.
  It is the `Last-Modified` header of the version's POM in the first repository that has one.
  Without one, logs a warning (shown with `--verbose`)."
  (memoize release-date*))
