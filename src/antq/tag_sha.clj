(ns ^:no-doc antq.tag-sha
  (:require
   [antq.log :as log]
   [antq.upgrade :as upgrade]
   [antq.upgrade.clojure]
   [antq.util.git :as u.git]
   [clojure.string :as str]
   [version-clj.core :as version]))

(def ^:private min-sha-length 7)

(defn- strip-v
  "version-clj ranks \"v0.2.0\" below \"0.1.0\" (the v is a qualifier), so
  compare without a leading v."
  [tag]
  (str/replace tag #"^[vV](?=\d)" ""))

(defn- compare-tags
  [a b]
  (let [c (version/version-compare (strip-v a) (strip-v b))]
    (if (zero? c)
      (compare a b)
      c)))

(defn matching-tag
  "Returns the tag whose commit starts with `sha`, or nil. When several tags
  match, the highest by version-clj wins, then the lexically greater name.
  Returns nil when the matching tags point at more than one commit, because
  `sha` is then an ambiguous prefix and a tag could name a different commit."
  [tag-commits sha]
  (when (and (string? sha) (<= min-sha-length (count sha)))
    (let [matches (filter (fn [[_ commit]] (str/starts-with? commit sha)) tag-commits)]
      (when (= 1 (count (distinct (map second matches))))
        (->> matches
             (map first)
             (sort compare-tags)
             (last))))))

(defn- entry
  [dep tag result]
  {:name (:name dep)
   :file (str (:file dep))
   :sha (:version dep)
   :tag tag
   :result result})

(defn tag-bare-shas!
  "For each Clojure git dep pinned by sha alone, looks for the tag on that
  commit. With `:upgrade`, writes the tag in front of `:git/sha`. Returns one
  entry per dep: {:name :file :sha :tag :result}, where :result is \"tagged\",
  \"taggable\", \"no-tag\" or \"tags-unreadable\". An ambiguous short sha
  is \"no-tag\"."
  [deps options]
  (let [written (volatile! #{})]
    (->> deps
         (filter #(and (= :clojure (:project %)) (= :git-sha (:type %))))
         (mapv (fn [dep]
                 (let [url (get-in dep [:extra :url])
                       commits (when url
                                 (try
                                   (u.git/tag-commits url)
                                   (catch Throwable e
                                     (log/error (format "Could not read tags of %s: %s" url (ex-message e)))
                                     nil)))]
                   (cond
                     (nil? commits)
                     (entry dep nil "tags-unreadable")

                     :else
                     (if-let [tag (matching-tag commits (:version dep))]
                       (if (:upgrade options)
                         (let [k [(:file dep) (:name dep) (:version dep)]]
                           ;; the first write tags every occurrence of this pin
                           (when-not (contains? @written k)
                             (spit (:file dep)
                                   (upgrade/upgrader (assoc dep
                                                            :type :git-sha-add-tag
                                                            :latest-version tag)))
                             (vswap! written conj k))
                           (entry dep tag "tagged"))
                         (entry dep tag "taggable"))
                       (entry dep nil "no-tag")))))))))
