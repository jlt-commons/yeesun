(ns ^:no-doc antq.tag-sha
  (:require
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
  match, the highest by version-clj wins, then the lexically greater name."
  [tag-commits sha]
  (when (and (string? sha) (<= min-sha-length (count sha)))
    (some->> tag-commits
             (filter (fn [[_ commit]] (str/starts-with? commit sha)))
             (map first)
             (seq)
             (sort compare-tags)
             (last))))
