(ns ^:no-doc antq.changelog
  (:require
   [antq.impl.resolver :as resolver]
   [antq.log :as log]
   [antq.util.dep :as u.dep]
   [antq.util.git :as u.git]
   [antq.util.url :as u.url]
   [clojure.string :as str]))

(def changelog-filenames
  #{"changelog.adoc"
    "changelog.md"
    "changelog.org"
    "changes.md"})

(defn- get-root-file-names
  [url lib rev]
  (try
    (resolver/root-file-names url lib rev)
    (catch Exception _
      ;; Ignore exception for fallback to diff url
      nil)))

(defmulti get-git-url
  (fn [version-checked-dep]
    (:type version-checked-dep)))

(defmethod get-git-url :default
  [_dep]
  nil)

(defmethod get-git-url :git-sha
  [dep]
  (get-in dep [:extra :url]))

(defmethod get-git-url :git-tag-and-sha
  [dep]
  (get-in dep [:extra :url]))

(defmethod get-git-url :github-tag
  [dep]
  (format "https://github.com/%s"
          (str/join "/" (take 2 (str/split (:name dep) #"/")))))

(defmethod get-git-url :java
  [dep]
  (u.dep/get-scm-url dep))

(defn get-changelog-url
  [{:as version-checked-dep :keys [latest-version]}]
  (when-let [url (get-git-url version-checked-dep)]
    (cond
      (str/starts-with? url "https://github.com/")
      (let [lib (symbol (:name version-checked-dep))
            latest-tag (or (u.git/find-tag url latest-version)
                           ;; If there isn't a tag for latest version
                           "head")
            file-names (get-root-file-names url lib latest-tag)
            changelog (when file-names
                        (some #(and (contains? changelog-filenames (str/lower-case %)) %)
                              file-names))]
        (when changelog
          (str (u.url/ensure-git-https-url url)
               "blob/" latest-tag "/" changelog)))

      :else
      (do (log/debug (str "Changelog is not supported for " url))
          nil))))
